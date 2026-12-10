package com.hn.heyneighbor.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class SupportRepository {

    private final JdbcTemplate jdbc;

    public SupportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> searchSupportRequests(
            String search,
            String status) {

        if (search == null || search.isBlank()) {

            return jdbc.queryForList(
                    """
                    SELECT
                        support_request_id,
                        subject,
                        description,
                        request_type,
                        status,
                        priority,
                        resolution_summary,
                        created_at
                    FROM support_request
                    WHERE status = ?
                    ORDER BY created_at DESC
                    LIMIT 200
                    """,
                    status
            );
        }

        return jdbc.queryForList(
                """
                SELECT
                    support_request_id,
                    subject,
                    description,
                    request_type,
                    status,
                    priority,
                    resolution_summary,
                    created_at
                FROM support_request
                WHERE status = ?
                AND (
                    LOWER(subject) LIKE LOWER(?)
                    OR LOWER(request_type) LIKE LOWER(?)
                )
                ORDER BY created_at DESC
                LIMIT 200
                """,
                status,
                "%" + search + "%",
                "%" + search + "%"
        );
    }

    public List<Map<String, Object>> searchSupportRequestsByType(
            String search,
            String requestType) {

        if (search == null || search.isBlank()) {

            return jdbc.queryForList(
                    """
                    SELECT
                        support_request_id,
                        subject,
                        description,
                        request_type,
                        status,
                        priority,
                        resolution_summary,
                        created_at
                    FROM support_request
                    WHERE request_type = ?
                    ORDER BY created_at DESC
                    LIMIT 200
                    """,
                    requestType
            );
        }

        return jdbc.queryForList(
                """
                SELECT
                    support_request_id,
                    subject,
                    description,
                    request_type,
                    status,
                    priority,
                    resolution_summary,
                    created_at
                FROM support_request
                WHERE request_type = ?
                AND (
                    LOWER(subject) LIKE LOWER(?)
                    OR LOWER(description) LIKE LOWER(?)
                )
                ORDER BY created_at DESC
                LIMIT 200
                """,
                requestType,
                "%" + search + "%",
                "%" + search + "%"
        );
    }

    public void updateRequest(
            int supportRequestId,
            String status,
            String priority,
            String resolutionSummary,
            String recommendedResolution,
            Integer escalatedToRoleId,
            String escalationReason) {

        jdbc.update(
                """
                UPDATE support_request
                SET
                    status = ?,
                    priority = ?,
                    resolution_summary = ?,
                    recommended_resolution = ?,
                    escalated_to_role_id = ?,
                    escalation_reason = ?,
                    updated_at = NOW()
                WHERE support_request_id = ?
                """,
                status,
                priority,
                resolutionSummary,
                recommendedResolution,
                escalatedToRoleId,
                escalationReason,
                supportRequestId
        );
    }

    public int getStatusCount(String status) {

        Integer count = jdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM support_request
                WHERE status = ?
                """,
                Integer.class,
                status
        );

        return count == null ? 0 : count;
    }

    public int getRequestTypeCount(String requestType) {

        Integer count = jdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM support_request
                WHERE request_type = ?
                """,
                Integer.class,
                requestType
        );

        return count == null ? 0 : count;
    }
}