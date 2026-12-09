package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** View Notifications (All Roles): in-app alerts stored in the notification table. */
@Repository
public class NotificationRepository {

    private final JdbcTemplate jdbc;

    public NotificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Adds an alert. type must be one of the notification_type values in the schema, e.g. new_message,
     * request_received, request_approved, request_declined, trade_proposed, exchange_reserved,
     * exchange_completed, exchange_cancelled, review_received, report_update.
     */
    public void create(long userId, String type, String title, String body, String entityType, Long entityId) {
        jdbc.update("""
                INSERT INTO notification (user_id, notification_type, title, body, related_entity_type, related_entity_id,
                                          is_read, created_at)
                VALUES (?, ?, ?, ?, ?, ?, false, now())
                """, userId, type, title.length() > 150 ? title.substring(0, 150) : title, body, entityType, entityId);
    }

    /** True when this user already has an unread new-message alert for this conversation (so we don't stack them). */
    public boolean hasUnreadMessageAlert(long userId, long conversationId) {
        Boolean found = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM notification WHERE user_id = ? AND notification_type = 'new_message'
                               AND related_entity_type = 'conversation' AND related_entity_id = ? AND is_read = false)
                """, Boolean.class, userId, conversationId);
        return Boolean.TRUE.equals(found);
    }

    public List<Map<String, Object>> forUser(long userId) {
        return jdbc.queryForList("""
                SELECT notification_id, notification_type, title, body, related_entity_type, related_entity_id,
                       is_read, created_at
                FROM notification
                WHERE user_id = ?
                ORDER BY created_at DESC
                LIMIT 100
                """, userId);
    }

    public long unreadCount(long userId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM notification WHERE user_id = ? AND is_read = false", Long.class, userId);
        return n == null ? 0 : n;
    }

    /** Marks one of this user's alerts read and returns where it points, or empty if it is not theirs. */
    public Optional<Map<String, Object>> open(long notificationId, long userId) {
        jdbc.update("UPDATE notification SET is_read = true, read_at = COALESCE(read_at, now()) WHERE notification_id = ? AND user_id = ?",
                notificationId, userId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT notification_type, related_entity_type, related_entity_id FROM notification WHERE notification_id = ? AND user_id = ?",
                notificationId, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public void markAllRead(long userId) {
        jdbc.update("UPDATE notification SET is_read = true, read_at = now() WHERE user_id = ? AND is_read = false", userId);
    }

    /** Alerts about a conversation stop being "new" once the person opens it. */
    public void markConversationRead(long userId, long conversationId) {
        jdbc.update("""
                UPDATE notification SET is_read = true, read_at = now()
                WHERE user_id = ? AND is_read = false AND related_entity_type = 'conversation' AND related_entity_id = ?
                """, userId, conversationId);
    }
}
