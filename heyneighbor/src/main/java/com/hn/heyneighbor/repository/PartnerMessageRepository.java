package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Repository
public class PartnerMessageRepository {

    private final JdbcTemplate jdbc;

    public PartnerMessageRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Retrieve requests belonging to the partner's organization. */
    public List<Map<String, Object>> availableRequests(long userId) {

        return jdbc.queryForList("""
                SELECT r.request_id,
                       r.requester_user_id,
                       r.request_status,
                       l.title AS listing_title,
                       u.display_name AS requester_name
                FROM request r
                JOIN listing l ON l.listing_id = r.listing_id
                JOIN organization o ON o.organization_id = l.organization_id
                JOIN user_account u ON u.user_id = r.requester_user_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND r.requester_user_id <> o.owner_user_id
                ORDER BY r.requested_at DESC
                """, userId);
    }

    /** Open an existing conversation or create one for a request. */
    @Transactional
    public long openConversation(long requestId, long userId) {

        var requests = jdbc.queryForList("""
                SELECT r.requester_user_id
                FROM request r
                JOIN listing l ON l.listing_id = r.listing_id
                JOIN organization o ON o.organization_id = l.organization_id
                WHERE r.request_id = ?
                  AND o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND r.requester_user_id <> o.owner_user_id
                FOR UPDATE OF r
                """, requestId, userId);

        if (requests.isEmpty()) {
            throw new IllegalStateException("Request not found.");
        }

        long requesterId = ((Number) requests.get(0)
                .get("requester_user_id")).longValue();

        var existing = jdbc.queryForList("""
                SELECT conversation_id
                FROM conversation
                WHERE request_id = ?
                  AND conversation_type = 'request'
                  AND participant_user_ids = jsonb_build_array(
                      CAST(? AS integer), CAST(? AS integer))
                UNION
                SELECT conversation_id
                FROM conversation
                WHERE request_id = ?
                  AND conversation_type = 'request'
                  AND participant_user_ids = jsonb_build_array(
                      CAST(? AS integer), CAST(? AS integer))
                ORDER BY conversation_id
                LIMIT 1
                """, Long.class,
                requestId, userId, requesterId,
                requestId, requesterId, userId);

        if (!existing.isEmpty()) {
            return existing.get(0);
        }

        Long conversationId = jdbc.queryForObject("""
                INSERT INTO conversation (
                    conversation_type,
                    request_id,
                    is_locked,
                    participant_user_ids,
                    participant_status,
                    messages
                )
                VALUES (
                    'request',
                    ?,
                    false,
                    jsonb_build_array(
                        CAST(? AS integer),
                        CAST(? AS integer)
                    ),
                    jsonb_build_array(
                        jsonb_build_object(
                            'user_id', CAST(? AS integer),
                            'joined_at', CURRENT_TIMESTAMP,
                            'last_read_at', NULL,
                            'archived', false
                        ),
                        jsonb_build_object(
                            'user_id', CAST(? AS integer),
                            'joined_at', CURRENT_TIMESTAMP,
                            'last_read_at', NULL,
                            'archived', false
                        )
                    ),
                    '[]'::jsonb
                )
                RETURNING conversation_id
                """, Long.class,
                requestId,
                userId, requesterId,
                userId, requesterId);

        return conversationId;
    }

    /** Retrieve conversations belonging to the signed-in participant. */
    public List<Map<String, Object>> conversations(long userId) {

        return jdbc.queryForList("""
                SELECT c.conversation_id,
                       c.request_id,
                       c.is_locked,
                       c.last_message_at,
                       l.title AS listing_title,
                       u.display_name AS other_participant
                FROM conversation c
                JOIN request r ON r.request_id = c.request_id
                JOIN listing l ON l.listing_id = r.listing_id
                JOIN user_account u ON u.user_id =
                    CASE
                        WHEN r.requester_user_id = ?
                        THEN l.owner_user_id
                        ELSE r.requester_user_id
                    END
                WHERE c.conversation_type = 'request'
                  AND c.participant_user_ids @>
                      jsonb_build_array(CAST(? AS integer))
                  AND (l.owner_user_id = ?
                       OR r.requester_user_id = ?)
                ORDER BY COALESCE(
                    c.last_message_at, c.created_at
                ) DESC
                """, userId, userId, userId, userId);
    }

    /** Verify that the signed-in user belongs to the conversation. */
    public Map<String, Object> findConversation(
            long conversationId, long userId) {

        var results = jdbc.queryForList("""
                SELECT conversation_id,
                       request_id,
                       is_locked
                FROM conversation
                WHERE conversation_id = ?
                  AND conversation_type = 'request'
                  AND participant_user_ids @>
                      jsonb_build_array(CAST(? AS integer))
                """, conversationId, userId);

        return results.isEmpty() ? null : results.get(0);
    }

    /** Retrieve message history for an authorized participant. */
    public List<Map<String, Object>> messages(
            long conversationId, long userId) {

        return jdbc.queryForList("""
                SELECT (m ->> 'number')::integer AS message_number,
                       (m ->> 'sender_user_id')::integer AS sender_user_id,
                       u.display_name AS sender_name,
                       CASE
                           WHEN m ->> 'status' = 'removed'
                           THEN '[Message removed by moderation]'
                           ELSE m ->> 'text'
                       END AS message_text,
                       (m ->> 'sent_at')::timestamptz AS sent_at
                FROM conversation c
                CROSS JOIN LATERAL
                    jsonb_array_elements(c.messages) AS m
                LEFT JOIN user_account u
                    ON u.user_id = (m ->> 'sender_user_id')::integer
                WHERE c.conversation_id = ?
                  AND c.conversation_type = 'request'
                  AND c.participant_user_ids @>
                      jsonb_build_array(CAST(? AS integer))
                ORDER BY (m ->> 'number')::integer
                """, conversationId, userId);
    }

    /** Append a message to an existing authorized conversation. */
    @Transactional
    public void sendMessage(long conversationId,
                            long userId,
                            String message) {

        if (message == null || message.isBlank()
                || message.length() > 2000) {
            throw new IllegalStateException("Invalid message.");
        }

        int updated = jdbc.update("""
                UPDATE conversation c
                SET messages = COALESCE(c.messages, '[]'::jsonb)
                    || jsonb_build_array(
                        jsonb_build_object(
                            'number', COALESCE((
                                SELECT MAX((m ->> 'number')::integer)
                                FROM jsonb_array_elements(c.messages) AS m
                            ), 0) + 1,
                            'sender_user_id', CAST(? AS integer),
                            'text', CAST(? AS text),
                            'sent_at', CURRENT_TIMESTAMP,
                            'status', 'visible'
                        )
                    ),
                    last_message_at = CURRENT_TIMESTAMP
                WHERE c.conversation_id = ?
                  AND c.conversation_type = 'request'
                  AND c.is_locked = false
                  AND c.participant_user_ids @>
                      jsonb_build_array(CAST(? AS integer))
                  AND EXISTS (
                      SELECT 1
                      FROM user_account u
                      WHERE u.user_id = ?
                        AND u.account_status = 'active'
                  )
                  AND NOT EXISTS (
                      SELECT 1
                      FROM user_restriction ur
                      WHERE ur.user_id = ?
                        AND ur.restriction_type = 'no_messages'
                        AND ur.lifted_at IS NULL
                        AND ur.starts_at <= CURRENT_TIMESTAMP
                        AND ur.ends_at > CURRENT_TIMESTAMP
                  )
                """, userId, message.trim(),
                conversationId, userId, userId, userId);

        if (updated != 1) {
            throw new IllegalStateException(
                    "You cannot send messages in this conversation.");
        }
    }
}