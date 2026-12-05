package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Administrator: system settings and the fulfillment methods members can choose. */
@Repository
public class SettingsAdminRepository {

    private final JdbcTemplate jdbc;

    public SettingsAdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> settings() {
        return jdbc.queryForList("""
                SELECT s.setting_id, s.setting_key, s.setting_value, s.value_type, s.description,
                       s.updated_at, u.display_name AS updated_by
                FROM system_setting s
                LEFT JOIN user_account u ON u.user_id = s.updated_by_user_id
                ORDER BY s.setting_key
                """);
    }

    public Optional<Map<String, Object>> findSetting(String key) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT setting_key, setting_value, value_type FROM system_setting WHERE setting_key = ?", key);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public String value(String key) {
        List<String> rows = jdbc.queryForList(
                "SELECT setting_value FROM system_setting WHERE setting_key = ?", String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Changes the value only if it is still the one the administrator saw. */
    public int updateSetting(String key, String oldValue, String newValue, long adminId) {
        return jdbc.update("""
                UPDATE system_setting
                SET setting_value = ?, updated_by_user_id = ?, updated_at = now()
                WHERE setting_key = ? AND setting_value = ?
                """, newValue, adminId, key, oldValue);
    }

    public List<Map<String, Object>> fulfillmentMethods() {
        return jdbc.queryForList("""
                SELECT m.method_id, m.method_name, m.description, m.is_active,
                       (SELECT count(*) FROM listing l WHERE l.fulfillment_method_id = m.method_id) AS listing_count
                FROM fulfillment_method m
                ORDER BY m.method_id
                """);
    }

    public int activeMethodCount() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM fulfillment_method WHERE is_active", Integer.class);
        return n == null ? 0 : n;
    }

    public boolean methodNameTaken(String name) {
        Boolean taken = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM fulfillment_method WHERE lower(method_name) = lower(?))",
                Boolean.class, name);
        return Boolean.TRUE.equals(taken);
    }

    public void addMethod(String name, String description) {
        jdbc.update("INSERT INTO fulfillment_method (method_name, description) VALUES (?, ?)", name, description);
    }

    /** 0 when the method already had that state or does not exist. */
    public int setMethodActive(long methodId, boolean active) {
        return jdbc.update("UPDATE fulfillment_method SET is_active = ? WHERE method_id = ? AND is_active <> ?",
                active, methodId, active);
    }
}
