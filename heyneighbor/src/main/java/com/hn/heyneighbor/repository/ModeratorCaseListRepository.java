package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Community Moderator: moderation cases, escalations, warnings and restrictions in one place. */
@Repository
@SuppressWarnings({"SqlDialectInspection", "SqlNoDataSourceInspection"})
public class ModeratorCaseListRepository {

    private final JdbcTemplate jdbc;

    public ModeratorCaseListRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Moderation cases, newest activity first.
     *
     * @param view "all", "escalated" (case_status escalated) or "sanctions" (warnings and restrictions)
     * @param q    optional text matched against the case title, the person and the moderator
     */
    public List<Map<String, Object>> cases(String view, String q) {
        StringBuilder sql = new StringBuilder("""
                SELECT c.case_id, c.title, c.case_status, c.action_type, c.opened_at, c.action_taken_at,
                       c.closed_at, c.escalation_reason, c.escalated_at,
                       COALESCE(c.escalated_at, c.action_taken_at, c.opened_at) AS last_activity,
                       r.role_name AS escalated_to,
                       subj.display_name AS subject_name, m.display_name AS moderator_name,
                       rp.report_id, rp.report_type
                FROM moderation_case c
                LEFT JOIN user_account subj ON subj.user_id = c.subject_user_id
                LEFT JOIN user_account m    ON m.user_id = c.assigned_moderator_id
                LEFT JOIN role r            ON r.role_id = c.escalated_to_role_id
                LEFT JOIN LATERAL (SELECT report_id, report_type FROM report
                                   WHERE case_id = c.case_id ORDER BY report_id LIMIT 1) rp ON true
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if ("escalated".equals(view)) {
            sql.append(" AND c.case_status = 'escalated'");
        } else if ("sanctions".equals(view)) {
            sql.append(" AND c.action_type IN ('warning', 'restriction_applied')");
        }
        if (q != null) {
            sql.append(" AND (c.title ILIKE ? OR subj.display_name ILIKE ? OR m.display_name ILIKE ?)");
            String p = Like.contains(q);
            args.add(p);
            args.add(p);
            args.add(p);
        }
        sql.append(" ORDER BY last_activity DESC LIMIT 200");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    /** Every restriction, newest first, with whether it is still running. */
    public List<Map<String, Object>> restrictions() {
        return jdbc.queryForList("""
                SELECT ur.restriction_id, ur.restriction_type, ur.reason, ur.starts_at, ur.ends_at, ur.lifted_at,
                       (ur.lifted_at IS NULL AND ur.ends_at > now()) AS active,
                       u.display_name AS person_name, b.display_name AS imposed_by_name
                FROM user_restriction ur
                JOIN user_account u        ON u.user_id = ur.user_id
                LEFT JOIN user_account b   ON b.user_id = ur.imposed_by_user_id
                ORDER BY ur.starts_at DESC
                LIMIT 100
                """);
    }
}