package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class PartnerReportRepository {

    private final JdbcTemplate jdbc;

    public PartnerReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Retrieve community users who requested organization resources. */
    public List<Map<String, Object>> reportableUsers(long userId) {
        return jdbc.queryForList("""
                SELECT DISTINCT u.user_id, u.display_name
                FROM request r
                JOIN listing l ON l.listing_id = r.listing_id
                JOIN organization o ON o.organization_id = l.organization_id
                JOIN user_account u ON u.user_id = r.requester_user_id
                JOIN role ro ON ro.role_id = u.role_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND u.user_id <> o.owner_user_id
                  AND ro.role_name = 'community_user'
                ORDER BY u.display_name
                """, userId);
    }

    /** Retrieve exchanges associated with the partner's organization. */
    public List<Map<String, Object>> reportableExchanges(long userId) {
        return jdbc.queryForList("""
                SELECT e.exchange_id, l.title,
                       u.display_name AS recipient,
                       e.exchange_status
                FROM exchange e
                JOIN listing l ON l.listing_id = e.listing_id
                JOIN organization o ON o.organization_id = l.organization_id
                JOIN user_account u ON u.user_id = e.receiver_user_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND e.provider_user_id = o.owner_user_id
                ORDER BY e.created_at DESC
                """, userId);
    }

    /** Submit a user report to the Moderator. */
    public int reportUser(long userId, long reportedUserId,
                          String reason, String description) {

        return jdbc.update("""
                INSERT INTO report (
                    reporter_user_id,
                    report_type,
                    reported_user_id,
                    routed_to_role_id,
                    reason,
                    description,
                    report_status
                )
                SELECT ?, 'user', u.user_id, ro.role_id,
                       ?, ?, 'open'
                FROM user_account u
                JOIN role ro ON ro.role_name = 'moderator'
                WHERE u.user_id = ?
                  AND u.user_id <> ?
                  AND EXISTS (
                      SELECT 1
                      FROM request r
                      JOIN listing l ON l.listing_id = r.listing_id
                      JOIN organization o
                          ON o.organization_id = l.organization_id
                      JOIN role ur ON ur.role_id = u.role_id
                      WHERE r.requester_user_id = u.user_id
                        AND o.owner_user_id = ?
                        AND l.owner_user_id = o.owner_user_id
                        AND ur.role_name = 'community_user'
                  )
                """, userId, reason, description,
                reportedUserId, userId, userId);
    }

    /** Submit an exchange problem to the Support Coordinator. */
    public int reportExchange(long userId, long exchangeId,
                              String reason, String description) {

        return jdbc.update("""
                INSERT INTO support_request (
                    requester_user_id,
                    related_listing_id,
                    related_exchange_id,
                    request_type,
                    requested_role_id,
                    subject,
                    description,
                    status,
                    priority
                )
                SELECT ?, l.listing_id, e.exchange_id,
                       'exchange_problem', ro.role_id,
                       'Exchange problem #' || e.exchange_id,
                       ?, 'open', ?
                FROM exchange e
                JOIN listing l ON l.listing_id = e.listing_id
                JOIN organization o
                    ON o.organization_id = l.organization_id
                JOIN role ro
                    ON ro.role_name = 'support_coordinator'
                WHERE e.exchange_id = ?
                  AND o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND e.provider_user_id = o.owner_user_id
                """, userId,
                "Reason: " + reason + "\n" + description,
                "unsafe".equals(reason) ? "high" : "normal",
                exchangeId, userId);
    }
}
