package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Administrator: Community Partner organizations and their owner accounts. */
@Repository
public class PartnerAdminRepository {

    private final JdbcTemplate jdbc;

    public PartnerAdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Organizations, pending first. Both filters are optional. */
    public List<Map<String, Object>> search(String q, String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT o.organization_id, o.org_name, o.org_type, o.city, o.state, o.approval_status,
                       o.created_at, o.reviewed_at, u.display_name AS owner_name, u.email AS owner_email,
                       u.account_status AS owner_status
                FROM organization o
                JOIN user_account u ON u.user_id = o.owner_user_id
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (q != null) {
            sql.append(" AND (o.org_name ILIKE ? OR u.display_name ILIKE ? OR u.email ILIKE ?)");
            String pattern = Like.contains(q);
            args.add(pattern);
            args.add(pattern);
            args.add(pattern);
        }
        if (status != null) {
            sql.append(" AND o.approval_status = ?");
            args.add(status);
        }
        sql.append("""
                 ORDER BY CASE o.approval_status WHEN 'pending' THEN 0 WHEN 'approved' THEN 1 ELSE 2 END,
                          o.created_at DESC
                 LIMIT 200
                """);
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    /** The registration details, the owner account and who reviewed it. */
    public Optional<Map<String, Object>> find(long organizationId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT o.*, u.user_id AS owner_id, u.display_name AS owner_name, u.email AS owner_email,
                       u.account_status AS owner_status, reviewer.display_name AS reviewer_name,
                       (SELECT count(*) FROM listing l WHERE l.organization_id = o.organization_id) AS listing_count
                FROM organization o
                JOIN user_account u ON u.user_id = o.owner_user_id
                LEFT JOIN user_account reviewer ON reviewer.user_id = o.reviewed_by_user_id
                WHERE o.organization_id = ?
                """, organizationId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public Map<String, Long> counts() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT approval_status, count(*) AS n FROM organization GROUP BY approval_status");
        Map<String, Long> counts = new java.util.HashMap<>();
        for (Map<String, Object> r : rows) {
            counts.put((String) r.get("approval_status"), ((Number) r.get("n")).longValue());
        }
        return counts;
    }

    /** Changes the approval status only if it is still the one the administrator saw. 0 means someone else got there first. */
    public int changeApproval(long organizationId, String from, String to, long reviewerId, String rejectionReason) {
        return jdbc.update("""
                UPDATE organization
                SET approval_status = ?, reviewed_by_user_id = ?, reviewed_at = now(),
                    rejection_reason = ?, updated_at = now()
                WHERE organization_id = ? AND approval_status = ?
                """, to, reviewerId, rejectionReason, organizationId, from);
    }

    /**
     * Moves the owner account between two statuses (for example active to deactivated).
     */
    public void changeOwnerStatus(long ownerUserId, String from, String to, long changedBy, String reason) {
        jdbc.update("""
                UPDATE user_account
                SET account_status = ?, status_changed_by_user_id = ?, status_changed_at = now(),
                    status_reason = ?, updated_at = now()
                WHERE user_id = ? AND account_status = ?
                """, to, changedBy, reason, ownerUserId, from);
    }
}
