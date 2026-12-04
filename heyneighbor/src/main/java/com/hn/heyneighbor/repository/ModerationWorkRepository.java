package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Community Moderator: reported reviews, reported messages and reported users.
 * Everything the screens read or change in report, moderation_case, review, conversation,
 * user_restriction and notification for these three kinds of report lives here.
 * (Reported listings stay in ModerationCaseRepository.)
 */
@SuppressWarnings("ALL")
@Repository
public class ModerationWorkRepository {

    /** One row per report, with the reported content and the person who wrote it. */
    private static final String REPORT_SELECT = """
            SELECT r.report_id, r.report_type, r.reason, r.description, r.report_status, r.created_at,
                   r.case_id, r.reported_review_id, r.reported_conversation_id, r.reported_message_number,
                   r.reported_user_id,
                   reporter.display_name AS reporter_name,
                   c.case_status, c.escalated_to_role_id, c.escalation_reason, c.escalated_at,
                   esc.role_name AS escalated_to,
                   COALESCE(rv.reviewer_user_id, (msg.m ->> 'sender_user_id')::int, r.reported_user_id) AS subject_user_id,
                   subj.display_name AS subject_name,
                   subj.account_status AS subject_status,
                   subj_role.role_name AS subject_role,
                   CASE r.report_type
                        WHEN 'review'  THEN rv.comment
                        WHEN 'message' THEN msg.m ->> 'text'
                        ELSE subj.bio END AS content,
                   CASE r.report_type
                        WHEN 'review'  THEN rv.review_status
                        WHEN 'message' THEN COALESCE(msg.m ->> 'status', 'visible')
                        ELSE subj.account_status END AS content_status,
                   rv.overall_rating, rv.reliability_rating, rv.friendliness_rating,
                   reviewee.display_name AS reviewee_name,
                   l.title AS exchange_listing
            FROM report r
            JOIN user_account reporter ON reporter.user_id = r.reporter_user_id
            LEFT JOIN moderation_case c ON c.case_id = r.case_id
            LEFT JOIN role esc          ON esc.role_id = c.escalated_to_role_id
            LEFT JOIN review rv         ON rv.review_id = r.reported_review_id
            LEFT JOIN user_account reviewee ON reviewee.user_id = rv.reviewee_user_id
            LEFT JOIN exchange ex       ON ex.exchange_id = rv.exchange_id
            LEFT JOIN listing l         ON l.listing_id = ex.listing_id
            LEFT JOIN conversation conv ON conv.conversation_id = r.reported_conversation_id
            LEFT JOIN LATERAL (
                SELECT m FROM jsonb_array_elements(conv.messages) AS m
                WHERE (m ->> 'number')::int = r.reported_message_number
                LIMIT 1) msg ON true
            LEFT JOIN user_account subj ON subj.user_id =
                     COALESCE(rv.reviewer_user_id, (msg.m ->> 'sender_user_id')::int, r.reported_user_id)
            LEFT JOIN role subj_role    ON subj_role.role_id = subj.role_id
            """;

    private final JdbcTemplate jdbc;

    public ModerationWorkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ reading

    /** Reports of one type (review, message or user). status = null means open and in review. */
    public List<Map<String, Object>> queue(String type, String status, String reason) {
        StringBuilder sql = new StringBuilder(REPORT_SELECT).append(" WHERE r.report_type = ?");
        List<Object> args = new ArrayList<>();
        args.add(type);
        if (status == null) {
            sql.append(" AND r.report_status IN ('open', 'in_review')");
        } else if (!"all".equals(status)) {
            sql.append(" AND r.report_status = ?");
            args.add(status);
        }
        if (reason != null) {
            sql.append(" AND r.reason = ?");
            args.add(reason);
        }
        sql.append(" ORDER BY (r.report_status IN ('open', 'in_review')) DESC, r.created_at DESC LIMIT 200");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Optional<Map<String, Object>> findReport(long reportId) {
        List<Map<String, Object>> rows = jdbc.queryForList(REPORT_SELECT + " WHERE r.report_id = ?", reportId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Every message in the reported conversation, oldest first, with the sender's name. */
    public List<Map<String, Object>> thread(long conversationId) {
        return jdbc.queryForList("""
                SELECT (m ->> 'number')::int          AS number,
                       u.display_name                 AS sender_name,
                       m ->> 'text'                   AS text,
                       COALESCE(m ->> 'status', 'visible') AS status,
                       (m ->> 'sent_at')::timestamptz AS sent_at
                FROM conversation c
                CROSS JOIN LATERAL jsonb_array_elements(c.messages) WITH ORDINALITY AS t(m, ord)
                LEFT JOIN user_account u ON u.user_id = (m ->> 'sender_user_id')::int
                WHERE c.conversation_id = ?
                ORDER BY t.ord
                """, conversationId);
    }

    /** What a moderator needs before deciding: account, activity counts and ratings. */
    public Map<String, Object> userSnapshot(long userId) {
        return jdbc.queryForMap("""
                SELECT u.user_id, u.display_name, u.email, r.role_name, u.account_status,
                       u.created_at, u.last_login_at,
                       (SELECT count(*) FROM listing WHERE owner_user_id = u.user_id)           AS listings_posted,
                       (SELECT count(*) FROM exchange
                          WHERE exchange_status = 'completed'
                            AND (provider_user_id = u.user_id OR receiver_user_id = u.user_id)) AS exchanges_completed,
                       (SELECT count(*) FROM review
                          WHERE reviewee_user_id = u.user_id AND review_status = 'visible')     AS ratings_received,
                       (SELECT round(avg(overall_rating), 1) FROM review
                          WHERE reviewee_user_id = u.user_id AND review_status = 'visible')     AS average_rating,
                       (SELECT count(*) FROM user_restriction
                          WHERE user_id = u.user_id AND lifted_at IS NULL AND ends_at > now())  AS active_restrictions
                FROM user_account u
                JOIN role r ON r.role_id = u.role_id
                WHERE u.user_id = ?
                """, userId);
    }

    /** Earlier reports about this person: as the reported user, the author of a reported review or message, or a listing owner. */
    public List<Map<String, Object>> previousReports(long userId, long exceptReportId) {
        return jdbc.queryForList("""
                SELECT r.report_id, r.report_type, r.reason, r.report_status, r.created_at
                FROM report r
                LEFT JOIN review rv ON rv.review_id = r.reported_review_id
                LEFT JOIN listing l ON l.listing_id = r.reported_listing_id
                WHERE r.report_id <> ?
                  AND (r.reported_user_id = ?
                       OR rv.reviewer_user_id = ?
                       OR l.owner_user_id = ?
                       OR EXISTS (SELECT 1
                                  FROM conversation c
                                  CROSS JOIN LATERAL jsonb_array_elements(c.messages) AS m
                                  WHERE c.conversation_id = r.reported_conversation_id
                                    AND (m ->> 'number')::int = r.reported_message_number
                                    AND (m ->> 'sender_user_id')::int = ?))
                ORDER BY r.created_at DESC
                LIMIT 10
                """, exceptReportId, userId, userId, userId, userId);
    }

    /** Warnings, removals and restrictions already recorded against this person. */
    public List<Map<String, Object>> previousActions(long userId) {
        return jdbc.queryForList("""
                SELECT c.case_id, c.title, c.case_status, c.action_type, c.action_taken_at, c.opened_at
                FROM moderation_case c
                WHERE c.subject_user_id = ?
                ORDER BY c.opened_at DESC
                LIMIT 10
                """, userId);
    }

    public List<Map<String, Object>> restrictions(long userId) {
        return jdbc.queryForList("""
                SELECT restriction_id, restriction_type, reason, starts_at, ends_at, lifted_at,
                       (lifted_at IS NULL AND ends_at > now()) AS active
                FROM user_restriction
                WHERE user_id = ?
                ORDER BY starts_at DESC
                LIMIT 10
                """, userId);
    }

    /** Latest ratings other people left for this person. */
    public List<Map<String, Object>> recentRatings(long userId) {
        return jdbc.queryForList("""
                SELECT rv.review_id, rv.overall_rating, rv.comment, rv.review_status, rv.created_at,
                       a.display_name AS author_name
                FROM review rv
                JOIN user_account a ON a.user_id = rv.reviewer_user_id
                WHERE rv.reviewee_user_id = ?
                ORDER BY rv.created_at DESC
                LIMIT 5
                """, userId);
    }

    public List<Map<String, Object>> recentListings(long userId) {
        return jdbc.queryForList("""
                SELECT listing_id, title, listing_status, created_at
                FROM listing
                WHERE owner_user_id = ?
                ORDER BY created_at DESC
                LIMIT 5
                """, userId);
    }

    // ------------------------------------------------------------------ settings and permissions

    /** An integer system setting, or the fallback when it is missing or not a number. */
    public int settingInt(String key, int fallback) {
        List<String> rows = jdbc.queryForList(
                "SELECT setting_value FROM system_setting WHERE setting_key = ?", String.class, key);
        if (rows.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(rows.get(0).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------ changing data

    /** Opens a moderation case for the report if it has none yet and links the report to it. Returns the case id. */
    public long ensureCase(long reportId, long moderatorId, Long subjectUserId, String title,
                           Long targetReviewId, Long targetConversationId, Integer targetMessageNumber) {
        Long existing = jdbc.queryForObject("SELECT case_id FROM report WHERE report_id = ?", Long.class, reportId);
        if (existing != null) {
            return existing;
        }
        Long caseId = jdbc.queryForObject("""
                INSERT INTO moderation_case
                    (assigned_moderator_id, subject_user_id, title, case_status,
                     target_review_id, target_conversation_id, target_message_number)
                VALUES (?, ?, ?, 'under_review', ?, ?, ?)
                RETURNING case_id
                """, Long.class, moderatorId, subjectUserId, title, targetReviewId, targetConversationId,
                targetMessageNumber);
        jdbc.update("UPDATE report SET case_id = ?, report_status = 'in_review' WHERE report_id = ? AND report_status = 'open'",
                caseId, reportId);
        return caseId;
    }

    /** Records the decision on the case. closed = true also stamps closed_at. */
    public void recordDecision(long caseId, String status, String findings, String resolution,
                               String actionType, boolean closed) {
        jdbc.update("""
                UPDATE moderation_case
                SET case_status = ?, findings = ?, resolution = ?, action_type = ?,
                    action_taken_at = now(), updated_at = now(),
                    closed_at = CASE WHEN ? THEN now() ELSE closed_at END
                WHERE case_id = ?
                """, status, findings, resolution, actionType, closed, caseId);
    }

    /** Marks the case escalated. */
    public void recordEscalation(long caseId, String findings, String roleName, String reason) {
        jdbc.update("""
                UPDATE moderation_case
                SET case_status = 'escalated', findings = ?,
                    escalated_to_role_id = (SELECT role_id FROM role WHERE role_name = ?),
                    escalation_reason = ?, escalated_at = now(), updated_at = now()
                WHERE case_id = ?
                """, findings, roleName, reason, caseId);
    }

    /** Closes a report that is still open or in review. Returns 0 when somebody else already closed it. */
    public int closeReport(long reportId, String newStatus) {
        return jdbc.update("""
                UPDATE report
                SET report_status = ?, resolved_at = now()
                WHERE report_id = ? AND report_status IN ('open', 'in_review')
                """, newStatus, reportId);
    }

    /** Keeps the report open for the role it was escalated to. Returns 0 when it was already closed. */
    public int routeReport(long reportId, String roleName) {
        return jdbc.update("""
                UPDATE report
                SET report_status = 'in_review',
                    routed_to_role_id = (SELECT role_id FROM role WHERE role_name = ?)
                WHERE report_id = ? AND report_status IN ('open', 'in_review')
                """, roleName, reportId);
    }

    /** Takes a review out of public view. Returns 0 when it was already removed. */
    public int removeReview(long reviewId) {
        return jdbc.update("""
                UPDATE review SET review_status = 'removed', updated_at = now()
                WHERE review_id = ? AND review_status <> 'removed'
                """, reviewId);
    }

    /** Marks one message in the conversation as removed. Returns 0 when it was already removed or does not exist. */
    public int removeMessage(long conversationId, int messageNumber) {
        return jdbc.update("""
                UPDATE conversation c
                SET messages = (
                    SELECT jsonb_agg(CASE WHEN (m ->> 'number')::int = ?
                                          THEN jsonb_set(m, '{status}', '"removed"')
                                          ELSE m END
                                     ORDER BY ord)
                    FROM jsonb_array_elements(c.messages) WITH ORDINALITY AS t(m, ord))
                WHERE c.conversation_id = ?
                  AND EXISTS (SELECT 1 FROM jsonb_array_elements(c.messages) AS m
                              WHERE (m ->> 'number')::int = ?
                                AND COALESCE(m ->> 'status', 'visible') <> 'removed')
                """, messageNumber, conversationId, messageNumber);
    }

    public void addRestriction(long caseId, long userId, long imposedBy, String type, String reason, int days) {
        jdbc.update("""
                INSERT INTO user_restriction
                    (case_id, user_id, imposed_by_user_id, restriction_type, reason, starts_at, ends_at)
                VALUES (?, ?, ?, ?, ?, now(), now() + make_interval(days => ?))
                """, caseId, userId, imposedBy, type, reason, days);
    }

    /** Hands the matter to the Support Coordinators by opening a support request they can pick up. */
    public void openSupportRequest(long moderatorId, String subject, String description, String priority) {
        jdbc.update("""
                INSERT INTO support_request (requester_user_id, request_type, subject, description, status, priority)
                VALUES (?, 'other', ?, ?, 'open', ?)
                """, moderatorId, subject, description, priority);
    }

    public void notifyUser(long userId, String title, String body, long reportId) {
        jdbc.update("""
                INSERT INTO notification (user_id, notification_type, title, body, related_entity_type, related_entity_id)
                VALUES (?, 'report_update', ?, ?, 'report', ?)
                """, userId, title, body, reportId);
    }

    public long reporterId(long reportId) {
        Long id = jdbc.queryForObject("SELECT reporter_user_id FROM report WHERE report_id = ?", Long.class, reportId);
        return id == null ? 0 : id;
    }

    public boolean hasPermission(long userId, String permissionCode) {
        Boolean allowed = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM user_account u
                    JOIN role_permission rp ON rp.role_id = u.role_id
                    JOIN permission p       ON p.permission_id = rp.permission_id
                    WHERE u.user_id = ? AND u.account_status = 'active' AND p.permission_code = ?)
                """, Boolean.class, userId, permissionCode);
        return Boolean.TRUE.equals(allowed);
    }
}
