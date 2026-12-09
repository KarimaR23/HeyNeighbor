package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** Manage requests and exchanges belonging to the signed-in partner's organization. */
@Repository
public class PartnerRequestRepository {
    private final JdbcTemplate jdbc;

    public PartnerRequestRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> organizationForOwner(long ownerUserId) {
        return jdbc.queryForList("""
                SELECT organization_id, org_name, approval_status
                FROM organization
                WHERE owner_user_id = ?
                """, ownerUserId);
    }

    public List<Map<String, Object>> requestsForOwner(long ownerUserId) {
        return jdbc.queryForList("""
                SELECT r.request_id, r.request_status, r.message,
                       r.quantity_requested, r.requested_at, r.responded_at,
                       l.listing_id, l.title AS listing_title,
                       l.listing_type, l.offering_kind,
                       u.display_name AS requester_name,
                       o.org_name AS organization_name
                FROM request r
                JOIN listing l ON l.listing_id = r.listing_id
                JOIN organization o ON o.organization_id = l.organization_id
                JOIN user_account u ON u.user_id = r.requester_user_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                ORDER BY r.requested_at DESC, r.request_id DESC
                LIMIT 200
                """, ownerUserId);
    }

    /** Retrieve and lock a request and its listing during approval. */
    private Map<String, Object> findRequestForUpdate(
            long requestId, long userId) {

        var results = jdbc.queryForList("""
            SELECT r.request_id,
                   r.request_status,
                   r.requester_user_id,
                   r.quantity_requested,
                   r.offered_listing_id,
                   l.listing_id,
                   l.listing_type,
                   l.listing_status,
                   l.quantity_available,
                   l.fulfillment_method_id,
                   l.available_from,
                   l.expires_at
            FROM request r
            JOIN listing l ON l.listing_id = r.listing_id
            JOIN organization o
                ON o.organization_id = l.organization_id
            WHERE r.request_id = ?
              AND l.owner_user_id = ?
              AND o.owner_user_id = l.owner_user_id
              AND o.approval_status = 'approved'
            FOR UPDATE OF r, l
            """, requestId, userId);

        return results.isEmpty() ? null : results.get(0);
    }

    /** Approve a request and reserve the requested resources. */
    @Transactional
    public void approveRequest(long requestId, long userId) {

        var item = findRequestForUpdate(requestId, userId);

        if (item == null) {
            throw new IllegalStateException("Request not found.");
        }

        if (!"pending".equals(item.get("request_status"))) {
            throw new IllegalStateException("Only pending requests can be approved.");
        }

        if (!"active".equals(item.get("listing_status"))) {
            throw new IllegalStateException("This resource is not available.");
        }

        long listingId = ((Number) item.get("listing_id")).longValue();
        long requesterId = ((Number) item.get("requester_user_id")).longValue();
        long fulfillmentMethodId =
                ((Number) item.get("fulfillment_method_id")).longValue();

        Integer available = (Integer) item.get("quantity_available");
        Integer requested = (Integer) item.get("quantity_requested");

        // Prevent users from reserving their own resources.
        if (requesterId == userId) {
            throw new IllegalStateException("You cannot approve your own request.");
        }

        // Trade requests require separate trade handling.
        if ("trade".equals(item.get("listing_type"))) {
            throw new IllegalStateException("Trade requests require trade processing.");
        }

        // Use one unit when no requested quantity was specified.
        int quantity = requested == null ? 1 : requested;

        if (quantity < 1) {
            throw new IllegalStateException("Invalid requested quantity.");
        }

        if (available != null && quantity > available) {
            throw new IllegalStateException("Insufficient resources available.");
        }

        // Verify that the resource has not expired.
        Boolean expired = jdbc.queryForObject("""
            SELECT expires_at IS NOT NULL
                   AND expires_at <= CURRENT_TIMESTAMP
            FROM listing
            WHERE listing_id = ?
            """, Boolean.class, listingId);

        if (Boolean.TRUE.equals(expired)) {
            throw new IllegalStateException("This resource has expired.");
        }

        // Create the reserved exchange.
        jdbc.update("""
            INSERT INTO exchange (
                listing_id,
                provider_user_id,
                receiver_user_id,
                request_id,
                fulfillment_method_id,
                quantity,
                exchange_status
            )
            VALUES (?, ?, ?, ?, ?, ?, 'reserved')
            """, listingId, userId, requesterId, requestId,
                fulfillmentMethodId, quantity);

        // Mark the request as approved.
        jdbc.update("""
            UPDATE request
            SET request_status = 'approved',
                responded_at = CURRENT_TIMESTAMP,
                responded_by_user_id = ?
            WHERE request_id = ?
            """, userId, requestId);

        // Update the remaining quantity and listing status.
        Integer remaining = available == null
                ? null : available - quantity;

        String status = remaining == null || remaining == 0
                ? "reserved" : "active";

        jdbc.update("""
            UPDATE listing
            SET quantity_available = ?,
                listing_status = ?,
                updated_at = CURRENT_TIMESTAMP
            WHERE listing_id = ?
            """, remaining, status, listingId);
    }

    /** Decline a pending request belonging to the partner's organization. */
    @Transactional
    public void declineRequest(long requestId, long userId, String declineReason) {

        var item = findRequestForUpdate(requestId, userId);

        if (item == null) {
            throw new IllegalStateException("Request not found.");
        }

        if (!"pending".equals(item.get("request_status"))) {
            throw new IllegalStateException("Only pending requests can be declined.");
        }

        // Mark the request as declined and record the response.
        jdbc.update("""
            UPDATE request
            SET request_status = 'declined',
                responded_at = CURRENT_TIMESTAMP,
                responded_by_user_id = ?,
                decline_reason = ?
            WHERE request_id = ?
            """, userId, declineReason, requestId);
    }

    /** Mark an approved request and its reserved exchange as fulfilled. */
    @Transactional
    public void fulfillRequest(long requestId, long userId) {

        var item = findRequestForUpdate(requestId, userId);

        if (item == null) {
            throw new IllegalStateException("Request not found.");
        }

        if (!"approved".equals(item.get("request_status"))) {
            throw new IllegalStateException("Only approved requests can be fulfilled.");
        }

        long listingId = ((Number) item.get("listing_id")).longValue();
        long requesterId = ((Number) item.get("requester_user_id")).longValue();

        // Complete the reserved exchange.
        int updated = jdbc.update("""
            UPDATE exchange
            SET exchange_status = 'completed',
                completed_at = CURRENT_TIMESTAMP,
                completed_by_user_id = ?
            WHERE request_id = ?
              AND listing_id = ?
              AND provider_user_id = ?
              AND receiver_user_id = ?
              AND exchange_status = 'reserved'
            """, userId, requestId, listingId, userId, requesterId);

        if (updated != 1) {
            throw new IllegalStateException("Reserved exchange not found.");
        }

        // Mark the request as fulfilled.
        jdbc.update("""
            UPDATE request
            SET request_status = 'fulfilled'
            WHERE request_id = ?
            """, requestId);

        // Check for other outstanding reservations.
        Integer reservedCount = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM exchange
            WHERE listing_id = ?
              AND exchange_status = 'reserved'
            """, Integer.class, listingId);

        Integer available = (Integer) item.get("quantity_available");

        // Complete the listing only when all resources have been distributed.
        if ((available == null || available == 0)
                && reservedCount != null && reservedCount == 0) {

            jdbc.update("""
                UPDATE listing
                SET listing_status = 'completed',
                    completed_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE listing_id = ?
                   AND listing_status IN ('reserved', 'active')
                """, listingId);
        }
    }
}
