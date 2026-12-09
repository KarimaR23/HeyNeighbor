package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Messaging (All Roles, used here by Community Users).
 * A conversation keeps its messages inside the row, as the team's schema and sample data do:
 *   participant_user_ids  [1, 2]
 *   participant_status    [{user_id, joined_at, last_read_at, archived}]
 *   messages              [{number, sender_user_id, text, sent_at, status}]
 * Moderators mark a message's status 'removed' (ModerationWorkRepository); those are shown as removed.
 */
@Repository
public class MessageRepository {

    private final JdbcTemplate jdbc;

    public MessageRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * "this user is in the conversation" for a conversation row aliased c.
     * Padded with spaces: a text block drops the space before its closing quotes, so "AND" would touch it.
     */
    private static final String IS_PARTICIPANT = " c.participant_user_ids @> jsonb_build_array(?::int) ";

    /** Messages from others sent after this user last read the conversation (c), for one user id parameter twice. */
    private static final String UNREAD_COUNT = """
            (SELECT count(*) FROM jsonb_array_elements(COALESCE(c.messages, '[]'::jsonb)) AS um(m)
              WHERE (m ->> 'sender_user_id')::int <> ?
                AND (m ->> 'sent_at')::timestamptz > COALESCE(
                    (SELECT (s ->> 'last_read_at')::timestamptz FROM jsonb_array_elements(c.participant_status) AS us(s)
                      WHERE (s ->> 'user_id')::int = ? LIMIT 1), '-infinity'::timestamptz))""";

    /** Every conversation this user is part of, newest activity first, with the other person and the last message. */
    public List<Map<String, Object>> inbox(long userId) {
        return jdbc.queryForList("""
                SELECT c.conversation_id, c.conversation_type, c.is_locked,
                       COALESCE(c.last_message_at, c.created_at) AS last_activity,
                       COALESCE(l.title, rl.title, el.title) AS listing_title,
                       COALESCE(c.listing_id, r.listing_id, e.listing_id) AS listing_id,
                       other.user_id AS other_id, other.display_name AS other_name, other.avatar_image AS other_avatar,
                       last_msg.m ->> 'text' AS last_text,
                       COALESCE(last_msg.m ->> 'status', 'visible') AS last_status,
                       (last_msg.m ->> 'sender_user_id')::int = ? AS last_is_mine,
                """ + UNREAD_COUNT + """
                 AS unread
                FROM conversation c
                LEFT JOIN listing l ON l.listing_id = c.listing_id
                LEFT JOIN request r ON r.request_id = c.request_id
                LEFT JOIN listing rl ON rl.listing_id = r.listing_id
                LEFT JOIN exchange e ON e.exchange_id = c.exchange_id
                LEFT JOIN listing el ON el.listing_id = e.listing_id
                LEFT JOIN LATERAL (
                    SELECT (p.value)::int AS uid FROM jsonb_array_elements_text(c.participant_user_ids) p
                    WHERE (p.value)::int <> ? LIMIT 1) o ON true
                LEFT JOIN user_account other ON other.user_id = o.uid
                LEFT JOIN LATERAL (
                    SELECT m FROM jsonb_array_elements(COALESCE(c.messages, '[]'::jsonb)) WITH ORDINALITY AS t(m, ord)
                    ORDER BY t.ord DESC LIMIT 1) last_msg ON true
                WHERE """ + IS_PARTICIPANT + """
                ORDER BY COALESCE(c.last_message_at, c.created_at) DESC
                """, userId, userId, userId, userId, userId);
    }

    /** One conversation's header (other person, listing) if this user is in it. */
    public Optional<Map<String, Object>> conversation(long conversationId, long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT c.conversation_id, c.conversation_type, c.is_locked, c.created_at, c.request_id, c.exchange_id,
                       COALESCE(l.title, rl.title, el.title) AS listing_title,
                       COALESCE(c.listing_id, r.listing_id, e.listing_id) AS listing_id,
                       other.user_id AS other_id, other.display_name AS other_name, other.avatar_image AS other_avatar,
                       r.request_status, e.exchange_status
                FROM conversation c
                LEFT JOIN listing l ON l.listing_id = c.listing_id
                LEFT JOIN request r ON r.request_id = c.request_id
                LEFT JOIN listing rl ON rl.listing_id = r.listing_id
                LEFT JOIN exchange e ON e.exchange_id = COALESCE(c.exchange_id, (SELECT ex.exchange_id FROM exchange ex WHERE ex.request_id = c.request_id))
                LEFT JOIN listing el ON el.listing_id = e.listing_id
                LEFT JOIN LATERAL (
                    SELECT (p.value)::int AS uid FROM jsonb_array_elements_text(c.participant_user_ids) p
                    WHERE (p.value)::int <> ? LIMIT 1) o ON true
                LEFT JOIN user_account other ON other.user_id = o.uid
                WHERE c.conversation_id = ? AND """ + IS_PARTICIPANT, userId, conversationId, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** The messages in order, with who sent each. */
    public List<Map<String, Object>> messages(long conversationId) {
        return jdbc.queryForList("""
                SELECT (m ->> 'number')::int AS number,
                       (m ->> 'sender_user_id')::int AS sender_id,
                       u.display_name AS sender_name,
                       m ->> 'text' AS text,
                       COALESCE(m ->> 'status', 'visible') AS status,
                       (m ->> 'sent_at')::timestamptz AS sent_at
                FROM conversation c
                CROSS JOIN LATERAL jsonb_array_elements(COALESCE(c.messages, '[]'::jsonb)) WITH ORDINALITY AS t(m, ord)
                LEFT JOIN user_account u ON u.user_id = (m ->> 'sender_user_id')::int
                WHERE c.conversation_id = ?
                ORDER BY t.ord
                """, conversationId);
    }

    /** An existing question thread between these two people about this listing. */
    public Optional<Long> findInquiry(long listingId, long userA, long userB) {
        List<Long> ids = jdbc.queryForList("""
                SELECT conversation_id FROM conversation c
                WHERE c.conversation_type = 'inquiry' AND c.listing_id = ?
                  AND c.participant_user_ids @> jsonb_build_array(?::int, ?::int)
                ORDER BY conversation_id LIMIT 1
                """, Long.class, listingId, userA, userB);
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.get(0));
    }

    public Optional<Long> conversationForRequest(long requestId) {
        List<Long> ids = jdbc.queryForList(
                "SELECT conversation_id FROM conversation WHERE request_id = ? ORDER BY conversation_id LIMIT 1",
                Long.class, requestId);
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.get(0));
    }

    /** Starts a two-person conversation (type inquiry or request). Both have read it as of now. */
    public long create(String type, Long listingId, Long requestId, long userA, long userB) {
        Long id = jdbc.queryForObject("""
                INSERT INTO conversation (conversation_type, listing_id, request_id, is_locked, created_at,
                                          participant_user_ids, participant_status, messages)
                VALUES (?, ?, ?, false, now(),
                        jsonb_build_array(?::int, ?::int),
                        jsonb_build_array(
                            jsonb_build_object('user_id', ?::int, 'joined_at', now(), 'last_read_at', now(), 'archived', false),
                            jsonb_build_object('user_id', ?::int, 'joined_at', now(), 'last_read_at', now(), 'archived', false)),
                        '[]'::jsonb)
                RETURNING conversation_id
                """, Long.class, type, listingId, requestId, userA, userB, userA, userB);
        return id == null ? 0 : id;
    }

    /** Links a request's conversation to the exchange created when the request was accepted. */
    public void attachExchange(long conversationId, long exchangeId) {
        jdbc.update("UPDATE conversation SET exchange_id = ? WHERE conversation_id = ? AND exchange_id IS NULL",
                exchangeId, conversationId);
    }

    /**
     * Adds a message from a participant to an unlocked conversation.
     * Returns the new message number, or 0 if the sender is not in it or it is locked.
     */
    public int append(long conversationId, long senderId, String text) {
        List<Integer> numbers = jdbc.queryForList("""
                UPDATE conversation c
                SET messages = COALESCE(c.messages, '[]'::jsonb) || jsonb_build_array(jsonb_build_object(
                        'number', COALESCE(jsonb_array_length(c.messages), 0) + 1,
                        'sender_user_id', ?::int,
                        'text', ?::text,
                        'sent_at', now(),
                        'status', 'visible')),
                    last_message_at = now(),
                    participant_status = (
                        SELECT jsonb_agg(CASE WHEN (s ->> 'user_id')::int = ?
                                              THEN jsonb_set(jsonb_set(s, '{last_read_at}', to_jsonb(now())), '{archived}', 'false'::jsonb)
                                              ELSE jsonb_set(s, '{archived}', 'false'::jsonb) END)
                        FROM jsonb_array_elements(c.participant_status) AS us(s))
                WHERE c.conversation_id = ? AND c.is_locked = false AND """ + IS_PARTICIPANT + """
                RETURNING jsonb_array_length(c.messages)
                """, Integer.class, senderId, text, senderId, conversationId, senderId);
        return numbers.isEmpty() || numbers.get(0) == null ? 0 : numbers.get(0);
    }

    /** Remembers that this user has read everything in the conversation so far. */
    public void markRead(long conversationId, long userId) {
        jdbc.update("""
                UPDATE conversation c
                SET participant_status = (
                    SELECT jsonb_agg(CASE WHEN (s ->> 'user_id')::int = ?
                                          THEN jsonb_set(s, '{last_read_at}', to_jsonb(now())) ELSE s END)
                    FROM jsonb_array_elements(c.participant_status) AS us(s))
                WHERE c.conversation_id = ? AND """ + IS_PARTICIPANT, userId, conversationId, userId);
    }

    /** Unread messages across all of this user's conversations, for the top bar. */
    public long unreadTotal(long userId) {
        Long n = jdbc.queryForObject("SELECT COALESCE(sum(" + UNREAD_COUNT + "), 0) FROM conversation c WHERE " + IS_PARTICIPANT,
                Long.class, userId, userId, userId);
        return n == null ? 0 : n;
    }

    /** The other person in a two-person conversation. */
    public Optional<Long> otherParticipant(long conversationId, long userId) {
        List<Long> ids = jdbc.queryForList("""
                SELECT (p.value)::bigint FROM conversation c, jsonb_array_elements_text(c.participant_user_ids) p
                WHERE c.conversation_id = ? AND (p.value)::int <> ? LIMIT 1
                """, Long.class, conversationId, userId);
        return ids.isEmpty() ? Optional.empty() : Optional.of(ids.get(0));
    }

    /** One message (for reporting it), if this user is in the conversation. */
    public Optional<Map<String, Object>> message(long conversationId, int number, long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT (m ->> 'number')::int AS number, (m ->> 'sender_user_id')::int AS sender_id,
                       u.display_name AS sender_name, m ->> 'text' AS text
                FROM conversation c
                CROSS JOIN LATERAL jsonb_array_elements(COALESCE(c.messages, '[]'::jsonb)) AS um(m)
                LEFT JOIN user_account u ON u.user_id = (m ->> 'sender_user_id')::int
                WHERE c.conversation_id = ? AND (m ->> 'number')::int = ? AND """ + IS_PARTICIPANT,
                conversationId, number, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}
