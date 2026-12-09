package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Map;

@Repository
public class PartnerOrganizationRepository {

    private final JdbcTemplate jdbc;

    public PartnerOrganizationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Retrieve the organization belonging to the signed-in partner.
    public Map<String, Object> findByOwner(long userId) {
        return jdbc.queryForList("""
                SELECT organization_id, org_name, org_type,
                       description, services_offered, operating_hours,
                       contact_email, contact_phone, website_url,
                       street_address, city, state, postal_code,
                       latitude, longitude, approval_status
                FROM organization
                WHERE owner_user_id = ?
                """, userId)
                .stream()
                .findFirst()
                .orElse(null);
    }

    // Update the partner's own organization profile.
    public int updateOrganization(
            long userId,
            String orgName,
            String orgType,
            String description,
            String servicesOffered,
            String operatingHours,
            String contactEmail,
            String contactPhone,
            String websiteUrl,
            String streetAddress,
            String city,
            String state,
            String postalCode) {

        return jdbc.update("""
                UPDATE organization
                SET org_name = ?,
                    org_type = ?,
                    description = ?,
                    services_offered = ?,
                    operating_hours = ?,
                    contact_email = ?,
                    contact_phone = ?,
                    website_url = ?,
                    street_address = ?,
                    city = ?,
                    state = ?,
                    postal_code = ?,
                    latitude = CASE
                        WHEN street_address IS DISTINCT FROM ?
                          OR city IS DISTINCT FROM ?
                          OR state IS DISTINCT FROM ?
                          OR postal_code IS DISTINCT FROM ?
                        THEN NULL ELSE latitude END,
                    longitude = CASE
                        WHEN street_address IS DISTINCT FROM ?
                          OR city IS DISTINCT FROM ?
                          OR state IS DISTINCT FROM ?
                          OR postal_code IS DISTINCT FROM ?
                        THEN NULL ELSE longitude END,
                    updated_at = NOW()
                WHERE owner_user_id = ?
                """,
                orgName, orgType, description,
                servicesOffered, operatingHours,
                contactEmail, contactPhone, websiteUrl,
                streetAddress, city, state, postalCode,
                streetAddress, city, state, postalCode,
                streetAddress, city, state, postalCode,
                userId);
    }
}

