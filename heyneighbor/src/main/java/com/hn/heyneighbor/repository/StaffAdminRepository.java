package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/** Administrator: Moderator, Support Coordinator and Administrator accounts. */
@Repository
public class StaffAdminRepository {

    private final JdbcTemplate jdbc;

    public StaffAdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every staff account, administrators first. The password hash is never selected. */
    public List<Map<String, Object>> staff() {
        return jdbc.queryForList("""
                SELECT u.user_id, u.display_name, u.email, r.role_name, u.account_status, u.created_at,
                       u.last_login_at, creator.display_name AS created_by
                FROM user_account u
                JOIN role r ON r.role_id = u.role_id
                LEFT JOIN user_account creator ON creator.user_id = u.created_by_user_id
                WHERE r.role_name IN ('administrator', 'moderator', 'support_coordinator')
                ORDER BY r.role_name, u.display_name
                """);
    }

    public boolean emailTaken(String email) {
        Boolean taken = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM user_account WHERE lower(email) = lower(?))", Boolean.class, email);
        return Boolean.TRUE.equals(taken);
    }

    public boolean roleExists(String roleName) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM role WHERE role_name = ?)", Boolean.class, roleName);
        return Boolean.TRUE.equals(exists);
    }

    public int minPasswordLength() {
        List<String> rows = jdbc.queryForList(
                "SELECT setting_value FROM system_setting WHERE setting_key = 'account.min_password_length'", String.class);
        try {
            return rows.isEmpty() ? 8 : Math.max(8, Integer.parseInt(rows.get(0).trim()));
        } catch (NumberFormatException e) {
            return 8;
        }
    }

    /** Creates an active, email-verified staff account. Returns the new user_id. */
    public long create(String roleName, String email, String passwordHash, String displayName, long createdBy) {
        Long id = jdbc.queryForObject("""
                INSERT INTO user_account
                    (role_id, email, password_hash, account_status, email_verified, display_name, created_by_user_id)
                VALUES ((SELECT role_id FROM role WHERE role_name = ?), ?, ?, 'active', true, ?, ?)
                RETURNING user_id
                """, Long.class, roleName, email, passwordHash, displayName, createdBy);
        return id == null ? 0 : id;
    }
}
