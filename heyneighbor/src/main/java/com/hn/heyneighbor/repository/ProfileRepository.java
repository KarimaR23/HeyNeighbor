package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Profile Management (All Roles) and public user profiles for Community Users. */
@Repository
public class ProfileRepository {

    private final JdbcTemplate jdbc;

    public ProfileRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The signed-in user's own profile fields (no password). */
    public Map<String, Object> own(long userId) {
        return jdbc.queryForMap("""
                SELECT user_id, email, display_name, phone, avatar_image, bio, city, state, postal_code,
                       latitude, longitude, default_search_radius_miles, created_at
                FROM user_account WHERE user_id = ?
                """, userId);
    }

    /** The user's profile picture path for the top bar, or null when they have none. */
    public String avatarOf(long userId) {
        List<String> found = jdbc.queryForList("SELECT avatar_image FROM user_account WHERE user_id = ?", String.class, userId);
        return found.isEmpty() ? null : found.get(0);
    }

    public record ProfileUpdate(String displayName, String phone, String bio, String city, String state,
                                String postalCode, Integer radius, BigDecimal latitude, BigDecimal longitude,
                                String avatarImage) {
    }

    /** Saves profile edits. Location and avatar keep their old values when not given. */
    public void update(long userId, ProfileUpdate p) {
        jdbc.update("""
                UPDATE user_account
                SET display_name = ?, phone = ?, bio = ?, city = ?, state = ?, postal_code = ?,
                    default_search_radius_miles = ?,
                    latitude = COALESCE(?, latitude), longitude = COALESCE(?, longitude),
                    avatar_image = COALESCE(?, avatar_image),
                    updated_at = now()
                WHERE user_id = ?
                """, p.displayName(), p.phone(), p.bio(), p.city(), p.state(), p.postalCode(), p.radius(),
                p.latitude(), p.longitude(), p.avatarImage(), userId);
    }

    /** A Community User's or Community Partner's public profile, or empty for staff and inactive accounts. */
    public Optional<Map<String, Object>> publicProfile(long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT u.user_id, u.display_name, u.avatar_image, u.bio, u.city, u.state, u.created_at,
                       r.role_name, o.org_name,
                       o.org_type, o.description AS org_description, o.services_offered, o.operating_hours,
                       o.contact_email, o.contact_phone, o.website_url, o.street_address,
                       o.city AS org_city, o.state AS org_state, o.postal_code AS org_postal_code,
                       (SELECT round(avg(rv.overall_rating)::numeric, 1) FROM review rv
                         WHERE rv.reviewee_user_id = u.user_id AND rv.review_status = 'visible') AS rating,
                       (SELECT round(avg(rv.reliability_rating)::numeric, 1) FROM review rv
                         WHERE rv.reviewee_user_id = u.user_id AND rv.review_status = 'visible') AS reliability,
                       (SELECT round(avg(rv.friendliness_rating)::numeric, 1) FROM review rv
                         WHERE rv.reviewee_user_id = u.user_id AND rv.review_status = 'visible') AS friendliness,
                       (SELECT count(*) FROM review rv WHERE rv.reviewee_user_id = u.user_id AND rv.review_status = 'visible') AS review_count,
                       (SELECT count(*) FROM exchange e WHERE (e.provider_user_id = u.user_id OR e.receiver_user_id = u.user_id)
                           AND e.exchange_status = 'completed') AS exchange_count
                FROM user_account u
                JOIN role r ON r.role_id = u.role_id
                LEFT JOIN organization o ON o.owner_user_id = u.user_id
                WHERE u.user_id = ? AND u.account_status = 'active'
                  AND r.role_name IN ('community_user', 'community_partner')
                """, userId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Categories this person currently offers, for the "Services/Goods Offering" tags. */
    public List<String> offeringCategories(long userId) {
        return jdbc.queryForList("""
                SELECT DISTINCT c.name FROM listing l JOIN category c ON c.category_id = l.category_id
                WHERE l.owner_user_id = ? AND l.listing_status = 'active'
                ORDER BY c.name
                """, String.class, userId);
    }

    /** Visible reviews people left about this user, newest first. */
    public List<Map<String, Object>> reviewsAbout(long userId) {
        return jdbc.queryForList("""
                SELECT rv.review_id, rv.overall_rating, rv.reliability_rating, rv.friendliness_rating, rv.comment,
                       rv.created_at, reviewer.user_id AS reviewer_id, reviewer.display_name AS reviewer_name,
                       reviewer.avatar_image AS reviewer_avatar, l.title AS listing_title
                FROM review rv
                JOIN user_account reviewer ON reviewer.user_id = rv.reviewer_user_id
                JOIN exchange e ON e.exchange_id = rv.exchange_id
                JOIN listing l ON l.listing_id = e.listing_id
                WHERE rv.reviewee_user_id = ? AND rv.review_status = 'visible'
                ORDER BY rv.created_at DESC
                LIMIT 50
                """, userId);
    }

    /** True while a moderator restriction of this type (no_listings, no_messages, no_exchanges) is in force. */
    public boolean isRestricted(long userId, String restrictionType) {
        Boolean found = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM user_restriction
                    WHERE user_id = ? AND restriction_type = ? AND lifted_at IS NULL
                      AND starts_at <= now() AND ends_at > now())
                """, Boolean.class, userId, restrictionType);
        return Boolean.TRUE.equals(found);
    }

    public String displayName(long userId) {
        return jdbc.queryForObject("SELECT display_name FROM user_account WHERE user_id = ?", String.class, userId);
    }
}
