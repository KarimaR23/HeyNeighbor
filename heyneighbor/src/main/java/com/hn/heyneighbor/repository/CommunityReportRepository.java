package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Community User: Report Problem.
 * Listings, users, messages and reviews go to the Community Moderator queues (report.routed_to_role_id = moderator).
 * Problems with an exchange go to the Support Coordinator: a report routed to support_coordinator plus a
 * support_request (request_type exchange_problem) so it shows in the support queue.
 */
@Repository
public class CommunityReportRepository {

    private final JdbcTemplate jdbc;

    public CommunityReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** What is being reported, so the form can show it, or empty when it does not exist or is not this user's to report. */
    public Optional<Map<String, Object>> listingTarget(long listingId, long reporterId) {
        return one("""
                SELECT l.listing_id, l.title, l.owner_user_id AS subject_id, COALESCE(o.org_name, u.display_name) AS subject_name
                FROM listing l JOIN user_account u ON u.user_id = l.owner_user_id
                LEFT JOIN organization o ON o.organization_id = l.organization_id
                WHERE l.listing_id = ? AND l.owner_user_id <> ?
                """, listingId, reporterId);
    }

    public Optional<Map<String, Object>> userTarget(long userId, long reporterId) {
        return one("""
                SELECT u.user_id AS subject_id, u.display_name AS subject_name
                FROM user_account u JOIN role r ON r.role_id = u.role_id
                WHERE u.user_id = ? AND u.user_id <> ? AND r.role_name IN ('community_user', 'community_partner')
                """, userId, reporterId);
    }

    public Optional<Map<String, Object>> reviewTarget(long reviewId, long reporterId) {
        return one("""
                SELECT rv.review_id, rv.comment, rv.overall_rating, rv.reviewer_user_id AS subject_id, u.display_name AS subject_name
                FROM review rv JOIN user_account u ON u.user_id = rv.reviewer_user_id
                WHERE rv.review_id = ? AND rv.reviewer_user_id <> ? AND rv.review_status = 'visible'
                """, reviewId, reporterId);
    }

    public Optional<Map<String, Object>> exchangeTarget(long exchangeId, long reporterId) {
        return one("""
                SELECT e.exchange_id, e.listing_id, e.exchange_status, l.title,
                       other.user_id AS subject_id, other.display_name AS subject_name
                FROM exchange e JOIN listing l ON l.listing_id = e.listing_id
                JOIN user_account other ON other.user_id = CASE WHEN e.provider_user_id = ? THEN e.receiver_user_id ELSE e.provider_user_id END
                WHERE e.exchange_id = ? AND (e.provider_user_id = ? OR e.receiver_user_id = ?)
                """, reporterId, exchangeId, reporterId, reporterId);
    }

    /** True when this user already has an open or in-review report about the same thing. */
    public boolean hasOpenReport(long reporterId, String type, Long listingId, Long userId, Long conversationId,
                                 Integer messageNumber, Long reviewId, Long exchangeId) {
        Boolean found = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM report
                    WHERE reporter_user_id = ? AND report_type = ? AND report_status IN ('open', 'in_review')
                      AND reported_listing_id IS NOT DISTINCT FROM ?::int
                      AND reported_user_id IS NOT DISTINCT FROM ?::int
                      AND reported_conversation_id IS NOT DISTINCT FROM ?::int
                      AND reported_message_number IS NOT DISTINCT FROM ?::int
                      AND reported_review_id IS NOT DISTINCT FROM ?::int
                      AND reported_exchange_id IS NOT DISTINCT FROM ?::int)
                """, Boolean.class, reporterId, type, listingId, userId, conversationId, messageNumber, reviewId, exchangeId);
        return Boolean.TRUE.equals(found);
    }

    public long create(long reporterId, String type, Long listingId, Long userId, Long conversationId,
                       Integer messageNumber, Long reviewId, Long exchangeId, String routedToRole,
                       String reason, String description) {
        Long id = jdbc.queryForObject("""
                INSERT INTO report (reporter_user_id, report_type, reported_listing_id, reported_user_id,
                                    reported_conversation_id, reported_message_number, reported_review_id,
                                    reported_exchange_id, routed_to_role_id, reason, description, report_status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, (SELECT role_id FROM role WHERE role_name = ?), ?, ?, 'open', now())
                RETURNING report_id
                """, Long.class, reporterId, type, listingId, userId, conversationId, messageNumber, reviewId,
                exchangeId, routedToRole, reason, description);
        return id == null ? 0 : id;
    }

    /** Opens a Support Coordinator case for a problem during an exchange. */
    public long createExchangeSupportRequest(long requesterId, long exchangeId, long listingId, String subject,
                                             String description, String disputeType, String priority) {
        Long id = jdbc.queryForObject("""
                INSERT INTO support_request (requester_user_id, related_listing_id, related_exchange_id, request_type,
                                             subject, description, status, priority, dispute_type, created_at, updated_at)
                VALUES (?, ?, ?, 'exchange_problem', ?, ?, 'open', ?, ?, now(), now())
                RETURNING support_request_id
                """, Long.class, requesterId, listingId, exchangeId, subject, description, priority, disputeType);
        return id == null ? 0 : id;
    }

    /** Reports this user made, newest first, with a plain description of what each was about. */
    public List<Map<String, Object>> reportsBy(long reporterId) {
        return jdbc.queryForList("""
                SELECT r.report_id, r.report_type, r.reason, r.description, r.report_status, r.created_at, r.resolved_at,
                       COALESCE(l.title, el.title) AS listing_title,
                       u.display_name AS reported_user_name,
                       rv.comment AS review_comment,
                       role.role_name AS routed_to
                FROM report r
                LEFT JOIN listing l ON l.listing_id = r.reported_listing_id
                LEFT JOIN exchange e ON e.exchange_id = r.reported_exchange_id
                LEFT JOIN listing el ON el.listing_id = e.listing_id
                LEFT JOIN user_account u ON u.user_id = r.reported_user_id
                LEFT JOIN review rv ON rv.review_id = r.reported_review_id
                LEFT JOIN role ON role.role_id = r.routed_to_role_id
                WHERE r.reporter_user_id = ?
                ORDER BY r.created_at DESC
                """, reporterId);
    }

    private Optional<Map<String, Object>> one(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}
