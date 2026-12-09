package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Community User: Request Item or Service, Propose and Manage Trade, Complete Exchange, Rate and Review Exchange.
 * Uses the same request / exchange rules as the Community Partner pages (PartnerRequestRepository):
 * request pending -> approved (exchange 'reserved') -> fulfilled (exchange 'completed'),
 * or pending -> declined / withdrawn, and a reserved exchange can be cancelled.
 */
@Repository
public class ExchangeRepository {

    private final JdbcTemplate jdbc;

    public ExchangeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- requests

    /** This user's pending or approved request on the listing, so they cannot ask twice. */
    public Optional<Map<String, Object>> openRequestBy(long listingId, long requesterId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.request_id, r.request_status, r.offered_listing_id, r.offered_description, r.requested_at,
                       (SELECT c.conversation_id FROM conversation c WHERE c.request_id = r.request_id
                         ORDER BY c.conversation_id LIMIT 1) AS conversation_id
                FROM request r
                WHERE r.listing_id = ? AND r.requester_user_id = ? AND r.request_status IN ('pending', 'approved')
                ORDER BY r.requested_at DESC
                LIMIT 1
                """, listingId, requesterId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Listing facts needed to accept a request or trade, locked against a second request being approved at once. */
    public Optional<Map<String, Object>> listingForRequest(long listingId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT l.listing_id, l.owner_user_id, l.organization_id, l.listing_status, l.listing_type, l.title,
                       l.quantity_available, l.fulfillment_method_id,
                       (l.expires_at IS NOT NULL AND l.expires_at <= CURRENT_TIMESTAMP) AS is_expired,
                       owner.account_status AS owner_status, o.approval_status
                FROM listing l
                JOIN user_account owner ON owner.user_id = l.owner_user_id
                LEFT JOIN organization o ON o.organization_id = l.organization_id
                WHERE l.listing_id = ?
                FOR UPDATE OF l
                """, listingId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public long createRequest(long listingId, long requesterId, String message, Integer quantity,
                              Long offeredListingId, String offeredDescription) {
        Long id = jdbc.queryForObject("""
                INSERT INTO request (listing_id, requester_user_id, request_status, message, quantity_requested,
                                     offered_listing_id, offered_description, requested_at)
                VALUES (?, ?, 'pending', ?, ?, ?, ?, now())
                RETURNING request_id
                """, Long.class, listingId, requesterId, message, quantity, offeredListingId, offeredDescription);
        return id == null ? 0 : id;
    }

    /** A request on one of the owner's own (non-organization) listings, locked for approving or declining. */
    public Optional<Map<String, Object>> requestForOwner(long requestId, long ownerId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.request_id, r.listing_id, r.requester_user_id, r.request_status, r.quantity_requested,
                       r.offered_listing_id, r.message, l.title, l.listing_status, l.quantity_available,
                       l.fulfillment_method_id, l.listing_type,
                       (l.expires_at IS NOT NULL AND l.expires_at <= CURRENT_TIMESTAMP) AS is_expired
                FROM request r
                JOIN listing l ON l.listing_id = r.listing_id
                WHERE r.request_id = ? AND l.owner_user_id = ? AND l.organization_id IS NULL
                FOR UPDATE OF r, l
                """, requestId, ownerId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Requests on my listings (I am the owner), newest first. */
    public List<Map<String, Object>> incomingRequests(long ownerId) {
        return jdbc.queryForList(REQUEST_SELECT + """
                WHERE l.owner_user_id = ? AND l.organization_id IS NULL
                ORDER BY CASE r.request_status WHEN 'pending' THEN 0 WHEN 'approved' THEN 1 ELSE 2 END, r.requested_at DESC
                """, ownerId);
    }

    /** Requests and trade offers I made, on neighbors' and partners' listings. */
    public List<Map<String, Object>> outgoingRequests(long requesterId) {
        return jdbc.queryForList(REQUEST_SELECT + """
                WHERE r.requester_user_id = ?
                ORDER BY CASE r.request_status WHEN 'pending' THEN 0 WHEN 'approved' THEN 1 ELSE 2 END, r.requested_at DESC
                """, requesterId);
    }

    private static final String REQUEST_SELECT = """
            SELECT r.request_id, r.request_status, r.message, r.quantity_requested, r.requested_at, r.responded_at,
                   r.decline_reason, r.offered_description, r.offered_listing_id,
                   l.listing_id, l.title AS listing_title, l.listing_type, l.listing_status, l.quantity_unit,
                   c.name AS category_name,
                   ol.title AS offered_listing_title, ol.listing_status AS offered_listing_status,
                   requester.user_id AS requester_id, requester.display_name AS requester_name,
                   requester.avatar_image AS requester_avatar,
                   owner.user_id AS owner_id, COALESCE(o.org_name, owner.display_name) AS owner_name,
                   e.exchange_id, e.exchange_status,
                   (SELECT cv.conversation_id FROM conversation cv WHERE cv.request_id = r.request_id
                     ORDER BY cv.conversation_id LIMIT 1) AS conversation_id
            FROM request r
            JOIN listing l ON l.listing_id = r.listing_id
            JOIN category c ON c.category_id = l.category_id
            JOIN user_account requester ON requester.user_id = r.requester_user_id
            JOIN user_account owner ON owner.user_id = l.owner_user_id
            LEFT JOIN organization o ON o.organization_id = l.organization_id
            LEFT JOIN listing ol ON ol.listing_id = r.offered_listing_id
            LEFT JOIN exchange e ON e.request_id = r.request_id
            """;

    public void approveRequest(long requestId, long ownerId) {
        jdbc.update("""
                UPDATE request SET request_status = 'approved', responded_at = now(), responded_by_user_id = ?
                WHERE request_id = ? AND request_status = 'pending'
                """, ownerId, requestId);
    }

    public int declineRequest(long requestId, long ownerId, String reason) {
        return jdbc.update("""
                UPDATE request SET request_status = 'declined', responded_at = now(), responded_by_user_id = ?,
                                   decline_reason = ?
                WHERE request_id = ? AND request_status = 'pending'
                """, ownerId, reason, requestId);
    }

    /** The requester takes back a pending request. */
    public int withdrawRequest(long requestId, long requesterId) {
        return jdbc.update("""
                UPDATE request SET request_status = 'withdrawn', responded_at = now()
                WHERE request_id = ? AND requester_user_id = ? AND request_status = 'pending'
                """, requestId, requesterId);
    }

    // ---------------------------------------------------------------- exchanges

    public long createExchange(long listingId, long providerId, long receiverId, long requestId,
                               long fulfillmentMethodId, Integer quantity) {
        Long id = jdbc.queryForObject("""
                INSERT INTO exchange (listing_id, provider_user_id, receiver_user_id, request_id,
                                      fulfillment_method_id, quantity, exchange_status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, 'reserved', now())
                RETURNING exchange_id
                """, Long.class, listingId, providerId, receiverId, requestId, fulfillmentMethodId, quantity);
        return id == null ? 0 : id;
    }

    /** After approving: lower the quantity left, and reserve the listing when nothing is left (same rule as partners). */
    public void updateListingAfterApproval(long listingId, Integer remaining) {
        jdbc.update("""
                UPDATE listing
                SET quantity_available = ?, listing_status = ?, updated_at = now()
                WHERE listing_id = ?
                """, remaining, remaining == null || remaining <= 0 ? "reserved" : "active", listingId);
    }

    /** Reserve the listing a neighbor offered in an accepted trade, if it is still active and theirs. */
    public void reserveOfferedListing(long offeredListingId, long offererId) {
        jdbc.update("""
                UPDATE listing SET listing_status = 'reserved', updated_at = now()
                WHERE listing_id = ? AND owner_user_id = ? AND listing_status = 'active'
                """, offeredListingId, offererId);
    }

    /** One exchange where this user is the giver or the receiver, locked for completing or cancelling. */
    public Optional<Map<String, Object>> exchangeForParticipant(long exchangeId, long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT e.exchange_id, e.listing_id, e.provider_user_id, e.receiver_user_id, e.request_id,
                       e.exchange_status, e.quantity, l.title, l.quantity_available, l.organization_id,
                       r.offered_listing_id
                FROM exchange e
                JOIN listing l ON l.listing_id = e.listing_id
                JOIN request r ON r.request_id = e.request_id
                WHERE e.exchange_id = ? AND (e.provider_user_id = ? OR e.receiver_user_id = ?)
                FOR UPDATE OF e, l
                """, exchangeId, userId, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public int completeExchange(long exchangeId, long userId) {
        return jdbc.update("""
                UPDATE exchange SET exchange_status = 'completed', completed_at = now(), completed_by_user_id = ?
                WHERE exchange_id = ? AND exchange_status = 'reserved'
                """, userId, exchangeId);
    }

    public void markRequestFulfilled(long requestId) {
        jdbc.update("UPDATE request SET request_status = 'fulfilled' WHERE request_id = ? AND request_status = 'approved'", requestId);
    }

    /**
     * After an exchange completes: the listing is completed (and leaves the public feed) when nothing is left
     * and no other reservation is open, the same rule the partner pages use.
     */
    public void completeListingIfDone(long listingId) {
        jdbc.update("""
                UPDATE listing
                SET listing_status = 'completed', completed_at = now(), updated_at = now()
                WHERE listing_id = ?
                  AND listing_status IN ('reserved', 'active')
                  AND (quantity_available IS NULL OR quantity_available <= 0)
                  AND NOT EXISTS (SELECT 1 FROM exchange e WHERE e.listing_id = listing.listing_id AND e.exchange_status = 'reserved')
                """, listingId);
    }

    /** The listing a neighbor traded away is completed too. */
    public void completeOfferedListing(long offeredListingId) {
        jdbc.update("""
                UPDATE listing SET listing_status = 'completed', completed_at = now(), updated_at = now()
                WHERE listing_id = ? AND listing_status IN ('reserved', 'active')
                """, offeredListingId);
    }

    public int cancelExchange(long exchangeId, String reason) {
        return jdbc.update("""
                UPDATE exchange SET exchange_status = 'cancelled', cancelled_at = now(), cancel_reason = ?
                WHERE exchange_id = ? AND exchange_status = 'reserved'
                """, reason, exchangeId);
    }

    public void markRequestWithdrawn(long requestId) {
        jdbc.update("UPDATE request SET request_status = 'withdrawn', responded_at = COALESCE(responded_at, now()) WHERE request_id = ? AND request_status = 'approved'", requestId);
    }

    /** Give back the reserved quantity and put the listing back in the feed after a cancelled exchange. */
    public void reopenListing(long listingId, Integer quantityReturned) {
        jdbc.update("""
                UPDATE listing
                SET quantity_available = CASE WHEN quantity_available IS NULL OR ?::int IS NULL THEN quantity_available
                                              ELSE quantity_available + ?::int END,
                    listing_status = CASE WHEN listing_status = 'reserved'
                                           AND NOT EXISTS (SELECT 1 FROM exchange e WHERE e.listing_id = listing.listing_id
                                                           AND e.exchange_status = 'reserved')
                                          THEN 'active' ELSE listing_status END,
                    updated_at = now()
                WHERE listing_id = ?
                """, quantityReturned, quantityReturned, listingId);
    }

    /** Put a traded listing back in the feed when the trade is cancelled. */
    public void reopenOfferedListing(long offeredListingId) {
        jdbc.update("UPDATE listing SET listing_status = 'active', updated_at = now() WHERE listing_id = ? AND listing_status = 'reserved'",
                offeredListingId);
    }

    /** Reserved, completed and cancelled exchanges this user took part in, with whether they already reviewed. */
    public List<Map<String, Object>> exchangesFor(long userId) {
        return jdbc.queryForList("""
                SELECT e.exchange_id, e.exchange_status, e.quantity, e.created_at, e.completed_at, e.cancelled_at,
                       e.cancel_reason, e.request_id,
                       l.listing_id, l.title AS listing_title, l.listing_type, l.quantity_unit,
                       fm.method_name AS fulfillment_method,
                       (e.provider_user_id = ?) AS i_am_provider,
                       other.user_id AS other_id, COALESCE(o.org_name, other.display_name) AS other_name,
                       ol.title AS offered_listing_title,
                       EXISTS (SELECT 1 FROM review rv WHERE rv.exchange_id = e.exchange_id AND rv.reviewer_user_id = ?) AS reviewed,
                       (SELECT cv.conversation_id FROM conversation cv
                         WHERE cv.exchange_id = e.exchange_id OR cv.request_id = e.request_id
                         ORDER BY cv.conversation_id LIMIT 1) AS conversation_id
                FROM exchange e
                JOIN listing l ON l.listing_id = e.listing_id
                JOIN fulfillment_method fm ON fm.method_id = e.fulfillment_method_id
                JOIN request r ON r.request_id = e.request_id
                LEFT JOIN listing ol ON ol.listing_id = r.offered_listing_id
                JOIN user_account other ON other.user_id = CASE WHEN e.provider_user_id = ? THEN e.receiver_user_id ELSE e.provider_user_id END
                LEFT JOIN organization o ON o.organization_id = l.organization_id AND other.user_id = e.provider_user_id
                WHERE e.provider_user_id = ? OR e.receiver_user_id = ?
                ORDER BY CASE e.exchange_status WHEN 'reserved' THEN 0 WHEN 'completed' THEN 1 ELSE 2 END,
                         COALESCE(e.completed_at, e.cancelled_at, e.created_at) DESC
                """, userId, userId, userId, userId, userId);
    }

    // ---------------------------------------------------------------- reviews

    /** A completed exchange this user took part in and has not reviewed yet, with who they would review. */
    public Optional<Map<String, Object>> reviewableExchange(long exchangeId, long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT e.exchange_id, e.completed_at, l.title AS listing_title,
                       other.user_id AS reviewee_id, COALESCE(o.org_name, other.display_name) AS reviewee_name,
                       EXISTS (SELECT 1 FROM review rv WHERE rv.exchange_id = e.exchange_id AND rv.reviewer_user_id = ?) AS reviewed
                FROM exchange e
                JOIN listing l ON l.listing_id = e.listing_id
                JOIN user_account other ON other.user_id = CASE WHEN e.provider_user_id = ? THEN e.receiver_user_id ELSE e.provider_user_id END
                LEFT JOIN organization o ON o.organization_id = l.organization_id AND other.user_id = e.provider_user_id
                WHERE e.exchange_id = ? AND e.exchange_status = 'completed'
                  AND (e.provider_user_id = ? OR e.receiver_user_id = ?)
                """, userId, userId, exchangeId, userId, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public long createReview(long exchangeId, long reviewerId, long revieweeId, int overall, Integer reliability,
                             Integer friendliness, String comment) {
        // a second review of the same exchange inserts nothing and returns no row (one review per participant)
        List<Map<String, Object>> rows = jdbc.queryForList("""
                INSERT INTO review (exchange_id, reviewer_user_id, reviewee_user_id, overall_rating,
                                    reliability_rating, friendliness_rating, comment, review_status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'visible', now(), now())
                ON CONFLICT (exchange_id, reviewer_user_id) DO NOTHING
                RETURNING review_id
                """, exchangeId, reviewerId, revieweeId, overall, reliability, friendliness, comment);
        return rows.isEmpty() ? 0 : ((Number) rows.get(0).get("review_id")).longValue();
    }
}
