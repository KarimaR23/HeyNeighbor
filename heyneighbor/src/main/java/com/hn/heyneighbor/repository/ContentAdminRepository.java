package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Administrator: search listings, user profiles and reviews, and take administrative action on them. */
@Repository
@SuppressWarnings({"SqlDialectInspection", "SqlNoDataSourceInspection"})
public class ContentAdminRepository {

    private final JdbcTemplate jdbc;

    public ContentAdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> searchListings(String q, String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT l.listing_id AS id, l.title, l.listing_status AS status, l.created_at,
                       owner.display_name AS owner_name, c.name AS category_name,
                       (SELECT count(*) FROM report r WHERE r.reported_listing_id = l.listing_id) AS report_count
                FROM listing l
                JOIN user_account owner ON owner.user_id = l.owner_user_id
                LEFT JOIN category c    ON c.category_id = l.category_id
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (q != null) {
            sql.append(" AND (l.title ILIKE ? OR l.description ILIKE ? OR owner.display_name ILIKE ?)");
            String p = Like.contains(q);
            args.add(p);
            args.add(p);
            args.add(p);
        }
        if (status != null) {
            sql.append(" AND l.listing_status = ?");
            args.add(status);
        }
        sql.append(" ORDER BY l.created_at DESC LIMIT 100");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public List<Map<String, Object>> searchProfiles(String q, String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT u.user_id AS id, u.display_name, u.email, r.role_name, u.account_status AS status,
                       u.bio, u.created_at,
                       (SELECT count(*) FROM report x WHERE x.reported_user_id = u.user_id) AS report_count
                FROM user_account u
                JOIN role r ON r.role_id = u.role_id
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (q != null) {
            sql.append(" AND (u.display_name ILIKE ? OR u.email ILIKE ? OR u.bio ILIKE ?)");
            String p = Like.contains(q);
            args.add(p);
            args.add(p);
            args.add(p);
        }
        if (status != null) {
            sql.append(" AND u.account_status = ?");
            args.add(status);
        }
        sql.append(" ORDER BY u.display_name LIMIT 100");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public List<Map<String, Object>> searchReviews(String q, String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT rv.review_id AS id, rv.overall_rating, rv.comment, rv.review_status AS status, rv.created_at,
                       a.display_name AS author_name, t.display_name AS about_name,
                       (SELECT count(*) FROM report x WHERE x.reported_review_id = rv.review_id) AS report_count
                FROM review rv
                JOIN user_account a ON a.user_id = rv.reviewer_user_id
                JOIN user_account t ON t.user_id = rv.reviewee_user_id
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (q != null) {
            sql.append(" AND (rv.comment ILIKE ? OR a.display_name ILIKE ? OR t.display_name ILIKE ?)");
            String p = Like.contains(q);
            args.add(p);
            args.add(p);
            args.add(p);
        }
        if (status != null) {
            sql.append(" AND rv.review_status = ?");
            args.add(status);
        }
        sql.append(" ORDER BY rv.created_at DESC LIMIT 100");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    private static final String FIND_LISTING =
            "SELECT listing_status AS status, owner_user_id AS owner_id, title AS label FROM listing WHERE listing_id = ?";
    private static final String FIND_REVIEW =
            "SELECT review_status AS status, reviewer_user_id AS owner_id, 'review' AS label FROM review WHERE review_id = ?";
    private static final String FIND_PROFILE =
            "SELECT account_status AS status, user_id AS owner_id, display_name AS label, bio FROM user_account WHERE user_id = ?";
    private static final String SET_LISTING =
            "UPDATE listing SET listing_status = ?, updated_at = now() WHERE listing_id = ? AND listing_status = ?";
    private static final String SET_REVIEW =
            "UPDATE review SET review_status = ?, updated_at = now() WHERE review_id = ? AND review_status = ?";

    /** The current status and the person to tell, or empty when the item no longer exists. */
    public Optional<Map<String, Object>> find(String type, long id) {
        String sql;
        if ("listings".equals(type)) {
            sql = FIND_LISTING;
        } else if ("reviews".equals(type)) {
            sql = FIND_REVIEW;
        } else if ("profiles".equals(type)) {
            sql = FIND_PROFILE;
        } else {
            throw new IllegalArgumentException(type);
        }
        List<Map<String, Object>> rows = jdbc.queryForList(sql, id);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Sets the new status only if the item still has the status the administrator saw. */
    public int setStatus(String type, long id, String from, String to) {
        String sql;
        if ("listings".equals(type)) {
            sql = SET_LISTING;
        } else if ("reviews".equals(type)) {
            sql = SET_REVIEW;
        } else {
            throw new IllegalArgumentException(type);
        }
        return jdbc.update(sql, to, id, from);
    }

    /** Clears the free-text bio of a profile. 0 when it was already empty. */
    public int clearBio(long userId) {
        return jdbc.update("""
                UPDATE user_account SET bio = NULL, updated_at = now()
                WHERE user_id = ? AND bio IS NOT NULL AND bio <> ''
                """, userId);
    }

    public void notifyUser(long userId, String title, String body) {
        jdbc.update("""
                INSERT INTO notification (user_id, notification_type, title, body)
                VALUES (?, 'report_update', ?, ?)
                """, userId, title, body);
    }
}