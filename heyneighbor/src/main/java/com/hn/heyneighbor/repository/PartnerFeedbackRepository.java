package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class PartnerFeedbackRepository {

    private final JdbcTemplate jdbc;

    public PartnerFeedbackRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Retrieve visible feedback from recipients of organization resources. */
    public List<Map<String, Object>> feedbackForOwner(long userId) {
        return jdbc.queryForList("""
                SELECT rv.review_id,
                       rv.exchange_id,
                       l.title AS listing_title,
                       l.offering_kind,
                       u.display_name AS reviewer_name,
                       rv.overall_rating,
                       rv.reliability_rating,
                       rv.friendliness_rating,
                       rv.comment,
                       rv.created_at
                FROM review rv
                JOIN exchange e
                    ON e.exchange_id = rv.exchange_id
                JOIN listing l
                    ON l.listing_id = e.listing_id
                JOIN organization o
                    ON o.organization_id = l.organization_id
                JOIN user_account u
                    ON u.user_id = rv.reviewer_user_id
                WHERE o.owner_user_id = ?
                  AND l.owner_user_id = o.owner_user_id
                  AND e.provider_user_id = o.owner_user_id
                  AND rv.reviewee_user_id = o.owner_user_id
                  AND rv.reviewer_user_id = e.receiver_user_id
                  AND e.exchange_status = 'completed'
                  AND rv.review_status = 'visible'
                ORDER BY rv.created_at DESC
                """, userId);
    }
}