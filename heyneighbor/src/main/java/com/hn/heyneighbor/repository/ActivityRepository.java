package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/** Administrator: Monitor System Activity. Read-only counts and recent rows across the platform. */
@Repository
public class ActivityRepository {

    private final JdbcTemplate jdbc;

    public ActivityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** New things in the last N days next to the totals that need attention right now. */
    public Map<String, Object> summary(int days) {
        return jdbc.queryForMap("""
                SELECT (SELECT count(*) FROM user_account WHERE created_at >= now() - make_interval(days => ?)) AS new_accounts,
                       (SELECT count(*) FROM user_account WHERE account_status = 'pending')                      AS pending_accounts,
                       (SELECT count(*) FROM organization WHERE approval_status = 'pending')                     AS pending_partners,
                       (SELECT count(*) FROM listing WHERE created_at >= now() - make_interval(days => ?))      AS new_listings,
                       (SELECT count(*) FROM listing WHERE listing_status = 'active')                            AS active_listings,
                       (SELECT count(*) FROM request WHERE requested_at >= now() - make_interval(days => ?))    AS new_requests,
                       (SELECT count(*) FROM exchange WHERE created_at >= now() - make_interval(days => ?))     AS new_exchanges,
                       (SELECT count(*) FROM exchange WHERE exchange_status = 'completed'
                          AND completed_at >= now() - make_interval(days => ?))                                  AS completed_exchanges,
                       (SELECT count(*) FROM support_request WHERE created_at >= now() - make_interval(days => ?)) AS new_support_cases,
                       (SELECT count(*) FROM support_request WHERE status IN ('open','in_progress','waiting_on_user','escalated')) AS open_support_cases,
                       (SELECT count(*) FROM moderation_case WHERE opened_at >= now() - make_interval(days => ?)) AS new_moderation_cases,
                       (SELECT count(*) FROM moderation_case WHERE case_status IN ('open','under_review'))       AS open_moderation_cases,
                       (SELECT count(*) FROM moderation_case WHERE case_status = 'escalated')                    AS escalated_cases,
                       (SELECT count(*) FROM report WHERE report_status IN ('open','in_review'))                 AS open_reports,
                       (SELECT count(*) FROM user_restriction WHERE lifted_at IS NULL AND ends_at > now())       AS active_restrictions
                """, days, days, days, days, days, days, days);
    }

    public List<Map<String, Object>> recentAccounts() {
        return jdbc.queryForList("""
                SELECT u.display_name, u.email, r.role_name, u.account_status, u.created_at
                FROM user_account u JOIN role r ON r.role_id = u.role_id
                ORDER BY u.created_at DESC LIMIT 5
                """);
    }

    public List<Map<String, Object>> recentListings() {
        return jdbc.queryForList("""
                SELECT l.title, l.listing_status, l.created_at, u.display_name AS owner_name
                FROM listing l JOIN user_account u ON u.user_id = l.owner_user_id
                ORDER BY l.created_at DESC LIMIT 5
                """);
    }

    public List<Map<String, Object>> recentExchanges() {
        return jdbc.queryForList("""
                SELECT l.title, e.exchange_status, e.created_at,
                       p.display_name AS provider_name, r.display_name AS receiver_name
                FROM exchange e
                JOIN listing l      ON l.listing_id = e.listing_id
                JOIN user_account p ON p.user_id = e.provider_user_id
                JOIN user_account r ON r.user_id = e.receiver_user_id
                ORDER BY e.created_at DESC LIMIT 5
                """);
    }

    public List<Map<String, Object>> recentSupportCases() {
        return jdbc.queryForList("""
                SELECT s.subject, s.status, s.priority, s.created_at, u.display_name AS requester_name
                FROM support_request s JOIN user_account u ON u.user_id = s.requester_user_id
                ORDER BY s.created_at DESC LIMIT 5
                """);
    }

    public List<Map<String, Object>> recentModerationCases() {
        return jdbc.queryForList("""
                SELECT c.title, c.case_status, c.action_type, c.opened_at, m.display_name AS moderator_name
                FROM moderation_case c JOIN user_account m ON m.user_id = c.assigned_moderator_id
                ORDER BY c.opened_at DESC LIMIT 5
                """);
    }

    /** Cases a moderator escalated, newest first. */
    public List<Map<String, Object>> escalations() {
        return jdbc.queryForList("""
                SELECT c.case_id, c.title, c.escalation_reason, c.escalated_at, r.role_name AS escalated_to,
                       m.display_name AS moderator_name
                FROM moderation_case c
                JOIN user_account m ON m.user_id = c.assigned_moderator_id
                LEFT JOIN role r    ON r.role_id = c.escalated_to_role_id
                WHERE c.case_status = 'escalated'
                ORDER BY c.escalated_at DESC LIMIT 10
                """);
    }
}
