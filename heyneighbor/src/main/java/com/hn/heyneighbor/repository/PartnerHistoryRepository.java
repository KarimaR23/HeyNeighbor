package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class PartnerHistoryRepository {

    private final JdbcTemplate jdbc;

    public PartnerHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Retrieve previous and current organization listings. */
    public List<Map<String, Object>> listingHistory(long userId) {
        return jdbc.queryForList("""
                SELECT l.listing_id,
                       l.title,
                       l.offering_kind,
                       l.listing_status,
                       l.quantity_available,
                       l.created_at,
                       l.completed_at,
                       c.name AS category_name
                FROM listing l
                JOIN organization o
                    ON o.organization_id = l.organization_id
                JOIN category c
                    ON c.category_id = l.category_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                ORDER BY l.created_at DESC
                """, userId);
    }

    /** Retrieve completed distributions and services. */
    public List<Map<String, Object>> distributionHistory(long userId) {
        return jdbc.queryForList("""
                SELECT e.exchange_id,
                       l.listing_id,
                       l.title,
                       l.offering_kind,
                       r.request_id,
                       r.request_status,
                       u.display_name AS recipient,
                       e.quantity,
                       e.exchange_status,
                       e.completed_at
                FROM exchange e
                JOIN listing l
                    ON l.listing_id = e.listing_id
                JOIN request r
                    ON r.request_id = e.request_id
                JOIN user_account u
                    ON u.user_id = e.receiver_user_id
                JOIN organization o
                    ON o.organization_id = l.organization_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND e.provider_user_id = o.owner_user_id
                  AND e.exchange_status = 'completed'
                ORDER BY e.completed_at DESC
                """, userId);
    }
}
