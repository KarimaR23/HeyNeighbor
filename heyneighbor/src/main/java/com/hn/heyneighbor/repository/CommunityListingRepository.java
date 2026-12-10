package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class CommunityListingRepository {
    private final JdbcTemplate jdbc;

    /** Miles between the signed-in user ("me") and the listing ("l"), or NULL when either has no location. */
    private static final String DISTANCE = """
            CASE WHEN me.latitude IS NOT NULL AND me.longitude IS NOT NULL THEN
                3958.7613 * 2 * asin(sqrt(least(1.0, greatest(0.0,
                    power(sin(radians((l.latitude - me.latitude)::double precision) / 2), 2)
                    + cos(radians(me.latitude::double precision)) * cos(radians(l.latitude::double precision))
                    * power(sin(radians((l.longitude - me.longitude)::double precision) / 2), 2)
                ))))
            ELSE NULL END""";

    /** Columns every listing card needs. */
    private static final String CARD_COLUMNS = """
            SELECT l.listing_id, l.owner_user_id, l.listing_status, l.title, l.description, l.listing_type, l.offering_kind, l.trade_wanted,
                   l.city, l.postal_code, l.quantity_available, l.availability_notes,
                   l.listing_images, c.name AS category_name,
                   COALESCE(o.org_name, owner.display_name) AS posted_by,
                   -- organizations have no picture of their own, so show their initial instead of the manager's photo
                   CASE WHEN l.organization_id IS NULL THEN owner.avatar_image END AS poster_avatar,
                   fm.method_name AS fulfillment_method,
            """ + DISTANCE + " AS distance_miles\n";

    /** Joins and the rule for which listings are public: active listings from active owners and approved organizations. */
    private static final String VISIBLE = """
            JOIN user_account owner ON owner.user_id = l.owner_user_id
            JOIN category c ON c.category_id = l.category_id
            JOIN fulfillment_method fm ON fm.method_id = l.fulfillment_method_id
            LEFT JOIN organization o ON o.organization_id = l.organization_id
            JOIN user_account me ON me.user_id = ?
            WHERE l.listing_status = 'active'
              AND owner.account_status = 'active'
              AND (l.organization_id IS NULL OR o.approval_status = 'approved')
              AND (l.expires_at IS NULL OR l.expires_at > CURRENT_TIMESTAMP)
            """;

    /** Same joins as VISIBLE but any status, for a user's saved and recently viewed listings. Hidden and removed stay out. */
    private static final String ANY_STATUS = """
            JOIN user_account owner ON owner.user_id = l.owner_user_id
            JOIN category c ON c.category_id = l.category_id
            JOIN fulfillment_method fm ON fm.method_id = l.fulfillment_method_id
            LEFT JOIN organization o ON o.organization_id = l.organization_id
            JOIN user_account me ON me.user_id = ?
            WHERE l.listing_status NOT IN ('hidden', 'removed')
              AND owner.account_status = 'active'
              AND (l.organization_id IS NULL OR o.approval_status = 'approved')
            """;

    public CommunityListingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // ---------------------------------------------------------------- Request Item or Service: listing details

    /**
     * Everything the listing page shows, or empty when this viewer may not see it.
     * Neighbors see active, reserved and completed listings; the owner, and anyone who already
     * requested it, can also see it after it is deactivated, hidden or removed.
     */
    public Optional<Map<String, Object>> detail(long listingId, long viewerId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT l.listing_id, l.owner_user_id, l.organization_id, l.listing_status, l.title, l.description,
                       l.listing_type, l.offering_kind, l.trade_wanted, l.quantity_available, l.quantity_unit,
                       l.eligibility_info, l.availability_notes, l.pickup_dropoff_notes, l.listing_images,
                       l.city, l.postal_code, l.created_at, l.published_at, l.expires_at, l.completed_at,
                       l.category_id, c.name AS category_name, l.fulfillment_method_id,
                       fm.method_name AS fulfillment_method, fm.description AS fulfillment_description,
                       owner.display_name AS owner_name, owner.avatar_image AS owner_avatar,
                       owner.created_at AS owner_joined, owner.city AS owner_city, owner.bio AS owner_bio,
                       o.org_name, COALESCE(o.org_name, owner.display_name) AS posted_by,
                       o.operating_hours AS org_hours, o.street_address AS org_street, o.city AS org_city,
                       o.state AS org_state, o.postal_code AS org_postal_code, o.contact_phone AS org_phone,
                       CASE WHEN l.organization_id IS NULL THEN owner.avatar_image END AS poster_avatar,
                       (SELECT round(avg(rv.overall_rating)::numeric, 1) FROM review rv
                         WHERE rv.reviewee_user_id = owner.user_id AND rv.review_status = 'visible') AS owner_rating,
                       (SELECT count(*) FROM review rv
                         WHERE rv.reviewee_user_id = owner.user_id AND rv.review_status = 'visible') AS owner_review_count,
                       (SELECT count(*) FROM exchange e
                         WHERE (e.provider_user_id = owner.user_id OR e.receiver_user_id = owner.user_id)
                           AND e.exchange_status = 'completed') AS owner_exchange_count,
                       EXISTS (SELECT 1 FROM favorite f WHERE f.user_id = me.user_id AND f.listing_id = l.listing_id) AS is_favorite,
                       (SELECT count(*) FROM favorite f WHERE f.listing_id = l.listing_id) AS favorite_count,
                       (l.expires_at IS NOT NULL AND l.expires_at <= CURRENT_TIMESTAMP) AS is_expired,
                """ + DISTANCE + """
                 AS distance_miles
                FROM listing l
                JOIN user_account owner ON owner.user_id = l.owner_user_id
                JOIN category c ON c.category_id = l.category_id
                JOIN fulfillment_method fm ON fm.method_id = l.fulfillment_method_id
                LEFT JOIN organization o ON o.organization_id = l.organization_id
                JOIN user_account me ON me.user_id = ?
                WHERE l.listing_id = ?
                  AND (l.owner_user_id = me.user_id
                       OR EXISTS (SELECT 1 FROM request r WHERE r.listing_id = l.listing_id AND r.requester_user_id = me.user_id)
                       OR (l.listing_status IN ('active', 'reserved', 'completed')
                           AND owner.account_status = 'active'
                           AND (l.organization_id IS NULL OR o.approval_status = 'approved')))
                """, viewerId, listingId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** The viewer's own active listings they could offer in a trade (Propose and Manage Trade). */
    public List<Map<String, Object>> tradeableListings(long userId, long excludeListingId) {
        return jdbc.queryForList("""
                SELECT listing_id, title, listing_type, offering_kind
                FROM listing
                WHERE owner_user_id = ? AND organization_id IS NULL AND listing_status = 'active'
                  AND listing_id <> ?
                ORDER BY created_at DESC
                """, userId, excludeListingId);
    }

    /** Other active listings from the same person, for the listing page and public profile. */
    public List<Map<String, Object>> activeListingsOf(long ownerId, long viewerId, long excludeListingId, int limit) {
        return jdbc.queryForList(CARD_COLUMNS + "FROM listing l\n" + VISIBLE + """
                  AND l.owner_user_id = ? AND l.listing_id <> ?
                ORDER BY l.created_at DESC
                LIMIT ?
                """, viewerId, ownerId, excludeListingId, limit);
    }

    // ---------------------------------------------------------------- Manage Personal Listings

    /** Every listing this user posted as an individual, newest first, with requests, saves and views. */
    public List<Map<String, Object>> ownerListings(long ownerId) {
        return jdbc.queryForList("""
                SELECT l.listing_id, l.title, l.listing_status, l.listing_type, l.offering_kind, l.listing_images,
                       l.quantity_available, l.quantity_unit, l.created_at, l.updated_at, l.completed_at,
                       c.name AS category_name,
                       (SELECT count(*) FROM request r WHERE r.listing_id = l.listing_id AND r.request_status = 'pending') AS pending_requests,
                       (SELECT count(*) FROM favorite f WHERE f.listing_id = l.listing_id) AS favorite_count,
                       (SELECT count(*) FROM recent_view v WHERE v.listing_id = l.listing_id AND v.user_id <> l.owner_user_id) AS view_count,
                       EXISTS (SELECT 1 FROM exchange e WHERE e.listing_id = l.listing_id AND e.exchange_status = 'reserved') AS has_reserved_exchange
                FROM listing l
                JOIN category c ON c.category_id = l.category_id
                WHERE l.owner_user_id = ? AND l.organization_id IS NULL
                ORDER BY l.created_at DESC
                """, ownerId);
    }

    /** One of this user's own (non-organization) listings with everything the edit form needs, or empty. */
    public Optional<Map<String, Object>> ownedListing(long listingId, long ownerId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT l.listing_id, l.listing_status, l.title, l.description, l.category_id, l.listing_type,
                       l.offering_kind, l.trade_wanted, l.quantity_available, l.quantity_unit,
                       l.fulfillment_method_id, l.availability_notes, l.pickup_dropoff_notes, l.listing_images,
                       EXISTS (SELECT 1 FROM exchange e WHERE e.listing_id = l.listing_id AND e.exchange_status = 'reserved') AS has_reserved_exchange
                FROM listing l
                WHERE l.listing_id = ? AND l.owner_user_id = ? AND l.organization_id IS NULL
                """, listingId, ownerId);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Saves edits to the owner's listing. Completed, hidden and removed listings cannot be edited. */
    public int update(long listingId, NewListing n) {
        return jdbc.update("""
                UPDATE listing
                SET category_id = ?, fulfillment_method_id = ?, title = ?, description = ?,
                    listing_type = ?, offering_kind = ?, trade_wanted = ?, quantity_available = ?, quantity_unit = ?,
                    availability_notes = ?, pickup_dropoff_notes = ?,
                    listing_images = COALESCE(?, listing_images), updated_at = now()
                WHERE listing_id = ? AND owner_user_id = ? AND organization_id IS NULL
                  AND listing_status IN ('active', 'reserved', 'inactive', 'expired')
                """,
                n.categoryId(), n.fulfillmentMethodId(), n.title(), n.description(),
                n.listingType(), n.offeringKind(), n.tradeWanted(), n.quantity(), n.quantityUnit(),
                n.availabilityNotes(), n.pickupDropoffNotes(), n.imagesJson(), listingId, n.ownerId());
    }

    /**
     * Moves one of the owner's listings from one status to another, only if it is currently in one of the
     * allowed statuses and (when required) has no reserved exchange. Returns 1 when it changed.
     */
    public int changeStatus(long listingId, long ownerId, List<String> from, String to, boolean requireNoReservedExchange) {
        String placeholders = String.join(",", from.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>(List.of(to, listingId, ownerId));
        args.addAll(from);
        String sql = "UPDATE listing SET listing_status = ?, updated_at = now()"
                + ("completed".equals(to) ? ", completed_at = now()" : "")
                + " WHERE listing_id = ? AND owner_user_id = ? AND organization_id IS NULL AND listing_status IN (" + placeholders + ")"
                + (requireNoReservedExchange
                    ? " AND NOT EXISTS (SELECT 1 FROM exchange e WHERE e.listing_id = listing.listing_id AND e.exchange_status = 'reserved')"
                    : "");
        return jdbc.update(sql, args.toArray());
    }

    // ---------------------------------------------------------------- Favorites and Recently Viewed

    /** Remembers that this user opened the listing, keeping only their newest 50 (BR-55). */
    public void recordView(long userId, long listingId) {
        jdbc.update("""
                INSERT INTO recent_view (user_id, listing_id, last_viewed_at) VALUES (?, ?, now())
                ON CONFLICT (user_id, listing_id) DO UPDATE SET last_viewed_at = now()
                """, userId, listingId);
        jdbc.update("""
                DELETE FROM recent_view
                WHERE user_id = ? AND listing_id NOT IN (
                    SELECT listing_id FROM recent_view WHERE user_id = ? ORDER BY last_viewed_at DESC LIMIT 50)
                """, userId, userId);
    }

    /** Saves the listing as a favorite, or removes it if already saved. Returns true when it is now saved. */
    public boolean toggleFavorite(long userId, long listingId) {
        int removed = jdbc.update("DELETE FROM favorite WHERE user_id = ? AND listing_id = ?", userId, listingId);
        if (removed > 0) {
            return false;
        }
        jdbc.update("""
                INSERT INTO favorite (user_id, listing_id, created_at) VALUES (?, ?, now())
                ON CONFLICT (user_id, listing_id) DO NOTHING
                """, userId, listingId);
        return true;
    }

    public List<Map<String, Object>> favorites(long userId) {
        return jdbc.queryForList(CARD_COLUMNS + """
                , f.created_at AS saved_at
                FROM favorite f
                JOIN listing l ON l.listing_id = f.listing_id
                """ + ANY_STATUS + """
                  AND f.user_id = me.user_id
                ORDER BY f.created_at DESC
                """, userId);
    }

    public List<Map<String, Object>> recentlyViewedAll(long userId) {
        return jdbc.queryForList(CARD_COLUMNS + """
                , rv.last_viewed_at
                FROM recent_view rv
                JOIN listing l ON l.listing_id = rv.listing_id
                """ + ANY_STATUS + """
                  AND rv.user_id = me.user_id
                ORDER BY rv.last_viewed_at DESC
                LIMIT 50
                """, userId);
    }

    public List<Map<String, Object>> categories() {
        return jdbc.queryForList("SELECT category_id, name FROM category WHERE is_active = true ORDER BY display_order, name");
    }

    /** Pickup, drop-off and both: the fulfillment choices a new listing can use. */
    public List<Map<String, Object>> fulfillmentMethods() {
        return jdbc.queryForList("SELECT method_id, method_name, description FROM fulfillment_method WHERE is_active = true ORDER BY method_id");
    }

    /** City, ZIP and coordinates saved on the user's profile. A listing is placed at its owner's location. */
    public Map<String, Object> profileLocation(long userId) {
        return jdbc.queryForMap("SELECT city, postal_code, latitude, longitude FROM user_account WHERE user_id = ?", userId);
    }

    /** True while a moderator restriction stops this user from creating listings (Warn or Temporarily Restrict Users). */
    public boolean isBlockedFromListing(long userId) {
        Boolean blocked = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM user_restriction
                    WHERE user_id = ? AND restriction_type = 'no_listings'
                      AND lifted_at IS NULL AND starts_at <= now() AND ends_at > now())
                """, Boolean.class, userId);
        return Boolean.TRUE.equals(blocked);
    }

    /** What a Community User enters on the Post a Listing form, already checked by ListingService. */
    public record NewListing(long ownerId, int categoryId, int fulfillmentMethodId, String title, String description,
                             String listingType, String offeringKind, String tradeWanted, Integer quantity,
                             String quantityUnit, String availabilityNotes, String pickupDropoffNotes,
                             String imagesJson, String city, String postalCode, Object latitude, Object longitude) {
    }

    /** Saves a new active listing, published now, and returns its id. */
    public long create(NewListing n) {
        Long id = jdbc.queryForObject("""
                INSERT INTO listing
                    (owner_user_id, organization_id, category_id, listing_status, fulfillment_method_id,
                     title, description, listing_type, offering_kind, trade_wanted,
                     quantity_available, quantity_unit, availability_notes, pickup_dropoff_notes, listing_images,
                     city, postal_code, latitude, longitude,
                     created_at, updated_at, published_at)
                VALUES (?, NULL, ?, 'active', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), now())
                RETURNING listing_id
                """, Long.class,
                n.ownerId(), n.categoryId(), n.fulfillmentMethodId(), n.title(), n.description(),
                n.listingType(), n.offeringKind(), n.tradeWanted(), n.quantity(), n.quantityUnit(),
                n.availabilityNotes(), n.pickupDropoffNotes(), n.imagesJson(),
                n.city(), n.postalCode(), n.latitude(), n.longitude());
        return id == null ? 0 : id;
    }

    public boolean hasLocation(long userId) {
        Boolean found = jdbc.queryForObject("SELECT latitude IS NOT NULL AND longitude IS NOT NULL FROM user_account WHERE user_id = ?", Boolean.class, userId);
        return Boolean.TRUE.equals(found);
    }

    /** Browse page: search, category and distance filters, newest first. */
    public List<Map<String, Object>> browse(long userId, String query, Integer categoryId, Integer radiusMiles) {
        return find(userId, query, categoryId, radiusMiles, null, false, 100);
    }

    /** Home page "Explore" row: newest public listings from other neighbors. */
    public List<Map<String, Object>> newest(long userId, int limit) {
        return find(userId, null, null, null, null, true, limit);
    }

    /** Home page trades row: listings where the owner wants something in return. */
    public List<Map<String, Object>> trades(long userId, int limit) {
        return find(userId, null, null, null, "trade", true, limit);
    }

    /** Home page "Still interested?" row: listings this user opened recently that are still available. */
    public List<Map<String, Object>> recentlyViewed(long userId, int limit) {
        return jdbc.queryForList(CARD_COLUMNS + """
                FROM recent_view rv
                JOIN listing l ON l.listing_id = rv.listing_id
                """ + VISIBLE + """
                  AND rv.user_id = me.user_id
                ORDER BY rv.last_viewed_at DESC
                LIMIT ?
                """, userId, limit);
    }

    private List<Map<String, Object>> find(long userId, String query, Integer categoryId, Integer radiusMiles,
                                           String listingType, boolean othersOnly, int limit) {
        StringBuilder sql = new StringBuilder(CARD_COLUMNS).append("FROM listing l\n").append(VISIBLE);
        List<Object> args = new ArrayList<>();
        args.add(userId);
        if (othersOnly) {
            // home page rows show other neighbors' listings, not the user's own
            sql.append(" AND l.owner_user_id <> me.user_id");
        }
        if (query != null && !query.isBlank()) {
            sql.append(" AND (l.title ILIKE ? ESCAPE '\\' OR l.description ILIKE ? ESCAPE '\\')");
            args.add(Like.contains(query));
            args.add(Like.contains(query));
        }
        if (categoryId != null) {
            sql.append(" AND l.category_id = ?");
            args.add(categoryId);
        }
        if (listingType != null) {
            sql.append(" AND l.listing_type = ?");
            args.add(listingType);
        }
        if (radiusMiles != null) {
            sql.append(" AND me.latitude IS NOT NULL AND me.longitude IS NOT NULL AND (")
               .append(DISTANCE).append(") <= ?");
            args.add(radiusMiles);
        }
        sql.append(" ORDER BY l.created_at DESC LIMIT ?");
        args.add(limit);
        return jdbc.queryForList(sql.toString(), args.toArray());
    }
}
