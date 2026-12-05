package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.PartnerAdminRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Administrator: Manage Community Partner Accounts.
 * <ul>
 *   <li>approve: a pending (or earlier rejected) registration becomes approved; its listings can then reach the community</li>
 *   <li>reject: a pending registration is rejected, and a reason is required</li>
 *   <li>deactivate: an approved partner is deactivated and its owner account is deactivated too (reason required)</li>
 *   <li>reactivate: a deactivated partner is approved again and its owner account is active again</li>
 * </ul>
 */
@Service
public class PartnerAdminService {

    public static final List<String> ACTIONS = List.of("approve", "reject", "deactivate", "reactivate");
    static final int REASON_MAX = 500;

    public record Result(boolean ok, String message) {}

    private static class Refused extends RuntimeException {
        Refused(String message) { super(message); }
    }

    private final PartnerAdminRepository partners;
    private final TransactionTemplate transaction;

    public PartnerAdminService(PartnerAdminRepository partners, TransactionTemplate transaction) {
        this.partners = partners;
        this.transaction = transaction;
    }

    public Result change(long adminId, long organizationId, String action, String reason) {
        try {
            String message = transaction.execute(status -> apply(adminId, organizationId, action, reason));
            return new Result(true, message);
        } catch (Refused e) {
            return new Result(false, e.getMessage());
        }
    }

    private String apply(long adminId, long organizationId, String action, String reason) {
        Map<String, Object> org = partners.find(organizationId)
                .orElseThrow(() -> new Refused("That organization no longer exists."));
        String current = (String) org.get("approval_status");
        Optional<String> problem = check(current, action, reason);
        if (problem.isPresent()) {
            throw new Refused(problem.get());
        }
        String next = targetStatus(action);
        // An approval clears an old rejection reason; a rejection or deactivation keeps its reason
        String stored = "approve".equals(action) || "reactivate".equals(action) ? null : reason;
        if (partners.changeApproval(organizationId, current, next, adminId, stored) == 0) {
            throw new Refused("Someone else changed this organization while you were looking at it. Check its status and try again.");
        }
        long ownerId = ((Number) org.get("owner_id")).longValue();
        String ownerStatus = (String) org.get("owner_status");
        if ("deactivate".equals(action) && "active".equals(ownerStatus)) {
            partners.changeOwnerStatus(ownerId, "active", "deactivated", adminId, reason);
        } else if ("reactivate".equals(action) && "deactivated".equals(ownerStatus)) {
            partners.changeOwnerStatus(ownerId, "deactivated", "active", adminId, "Partner reactivated");
        } else if ("approve".equals(action) && "pending".equals(ownerStatus)) {
            partners.changeOwnerStatus(ownerId, "pending", "active", adminId, "Partner registration approved");
        }
        return org.get("org_name") + ": " + current + " to " + next + ".";
    }

    static String targetStatus(String action) {
        return switch (action == null ? "" : action) {
            case "approve", "reactivate" -> "approved";
            case "reject" -> "rejected";
            case "deactivate" -> "deactivated";
            default -> null;
        };
    }

    /** Rules that need no database. Empty means allowed. */
    static Optional<String> check(String currentStatus, String action, String reason) {
        if (targetStatus(action) == null) {
            return Optional.of("Choose one of the listed actions.");
        }
        boolean allowed = switch (action) {
            case "approve" -> "pending".equals(currentStatus) || "rejected".equals(currentStatus);
            case "reject" -> "pending".equals(currentStatus);
            case "deactivate" -> "approved".equals(currentStatus);
            default -> "deactivated".equals(currentStatus);   // reactivate
        };
        if (!allowed) {
            return Optional.of("You cannot " + action + " an organization that is " + currentStatus + ".");
        }
        if (("reject".equals(action) || "deactivate".equals(action)) && reason == null) {
            return Optional.of("Enter a reason. The organization will see it.");
        }
        if (reason != null && reason.length() > REASON_MAX) {
            return Optional.of("The reason must be " + REASON_MAX + " characters or fewer.");
        }
        return Optional.empty();
    }
}
