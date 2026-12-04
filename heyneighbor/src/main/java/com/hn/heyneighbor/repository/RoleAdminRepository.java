package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Administrator: system roles, the permissions each role holds, and the role of one account. */
@Repository
public class RoleAdminRepository {

    private final JdbcTemplate jdbc;

    public RoleAdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every role with the number of accounts that hold it. */
    public List<Map<String, Object>> roles() {
        return jdbc.queryForList("""
                SELECT r.role_id, r.role_name, r.description,
                       (SELECT count(*) FROM user_account u WHERE u.role_id = r.role_id) AS user_count,
                       (SELECT count(*) FROM role_permission rp WHERE rp.role_id = r.role_id) AS permission_count
                FROM role r
                ORDER BY r.role_id
                """);
    }

    public Optional<Map<String, Object>> findRole(String roleName) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT role_id, role_name, description FROM role WHERE role_name = ?", roleName);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** All permissions, each marked with whether this role holds it. */
    public List<Map<String, Object>> permissionGrid(long roleId) {
        return jdbc.queryForList("""
                SELECT p.permission_id, p.permission_code, p.permission_area, p.is_admin_only, p.description,
                       EXISTS (SELECT 1 FROM role_permission rp
                               WHERE rp.role_id = ? AND rp.permission_id = p.permission_id) AS granted
                FROM permission p
                ORDER BY p.permission_area, p.permission_code
                """, roleId);
    }

    public void grant(long roleId, long permissionId) {
        jdbc.update("""
                INSERT INTO role_permission (role_id, permission_id) VALUES (?, ?)
                ON CONFLICT (role_id, permission_id) DO NOTHING
                """, roleId, permissionId);
    }

    public void revoke(long roleId, long permissionId) {
        jdbc.update("DELETE FROM role_permission WHERE role_id = ? AND permission_id = ?", roleId, permissionId);
    }

    /** The account with its current role. */
    public Optional<Map<String, Object>> findAccount(long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT u.user_id, u.display_name, u.account_status, u.role_id, r.role_name
                FROM user_account u JOIN role r ON r.role_id = u.role_id
                WHERE u.user_id = ?
                """, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public int activeAdministrators() {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM user_account u JOIN role r ON r.role_id = u.role_id
                WHERE r.role_name = 'administrator' AND u.account_status = 'active'
                """, Integer.class);
        return count == null ? 0 : count;
    }

    /** Changes the role only if the account still has the role the administrator was looking at. */
    public int changeRole(long userId, long fromRoleId, String newRoleName) {
        return jdbc.update("""
                UPDATE user_account
                SET role_id = (SELECT role_id FROM role WHERE role_name = ?), updated_at = now()
                WHERE user_id = ? AND role_id = ?
                """, newRoleName, userId, fromRoleId);
    }
}