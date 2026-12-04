package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.RoleAdminRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Administrator: manage roles and permissions.
 * <ul>
 *   <li>Assign a role to an account. Partner accounts come from partner registration, so nobody is moved
 *       into or out of the Community Partner role here. Nobody changes their own role, and the last
 *       active administrator cannot be moved out of the role.</li>
 *   <li>Edit what a role may do. Only the four member and staff roles can be edited, administrator-only
 *       permissions cannot be given to them, and each role keeps the one permission that opens its home page.</li>
 * </ul>
 */
@Service
public class RoleAdminService {

    /** Roles whose permissions an administrator may edit. */
    public static final List<String> EDITABLE = List.of("community_user", "community_partner", "moderator", "support_coordinator");
    /** The permission each role needs to open its own part of the site (see AccessRules). */
    static final Map<String, String> CORE = Map.of(
            "community_user", "listing.browse",
            "community_partner", "request.view_org",
            "moderator", "report.view_listing",
            "support_coordinator", "support.respond");

    public record Result(boolean ok, String message) {}

    private static class Refused extends RuntimeException {
        Refused(String message) { super(message); }
    }

    private final RoleAdminRepository roles;
    private final TransactionTemplate transaction;

    public RoleAdminService(RoleAdminRepository roles, TransactionTemplate transaction) {
        this.roles = roles;
        this.transaction = transaction;
    }

    public Result assign(long adminId, long targetId, String newRole) {
        Optional<Map<String, Object>> found = roles.findAccount(targetId);
        if (found.isEmpty()) {
            return new Result(false, "That account no longer exists.");
        }
        Map<String, Object> account = found.get();
        String current = (String) account.get("role_name");
        Optional<String> problem = checkAssign(adminId, targetId, current, newRole,
                roles.findRole(newRole).isPresent(), roles.activeAdministrators(),
                "active".equals(account.get("account_status")));
        if (problem.isPresent()) {
            return new Result(false, problem.get());
        }
        int changed = roles.changeRole(targetId, ((Number) account.get("role_id")).longValue(), newRole);
        if (changed == 0) {
            return new Result(false, "Someone else changed this account while you were looking at it. Check it and try again.");
        }
        return new Result(true, account.get("display_name") + " is now " + newRole.replace('_', ' ') + ".");
    }

    /** Rules for assigning a role that need no database. Empty means allowed. */
    static Optional<String> checkAssign(long adminId, long targetId, String currentRole, String newRole,
                                        boolean roleExists, int activeAdmins, boolean targetActive) {
        if (newRole == null || !roleExists) {
            return Optional.of("Choose one of the listed roles.");
        }
        if (adminId == targetId) {
            return Optional.of("You cannot change your own role.");
        }
        if (newRole.equals(currentRole)) {
            return Optional.of("This account already has that role.");
        }
        if ("community_partner".equals(currentRole) || "community_partner".equals(newRole)) {
            return Optional.of("Community Partner accounts are created through partner registration, so they cannot be moved into or out of that role.");
        }
        if ("administrator".equals(currentRole) && targetActive && activeAdmins <= 1) {
            return Optional.of("This is the last active administrator and cannot be moved to another role.");
        }
        return Optional.empty();
    }

    /** Saves the full set of permissions the role should hold. */
    public Result savePermissions(String roleName, Set<Long> wanted) {
        if (!EDITABLE.contains(roleName)) {
            return new Result(false, "That role cannot be edited.");
        }
        try {
            String message = transaction.execute(status -> {
                Map<String, Object> role = roles.findRole(roleName)
                        .orElseThrow(() -> new Refused("That role no longer exists."));
                long roleId = ((Number) role.get("role_id")).longValue();
                List<Map<String, Object>> grid = roles.permissionGrid(roleId);
                String problem = checkPermissions(roleName, wanted, grid);
                if (problem != null) {
                    throw new Refused(problem);
                }
                int added = 0;
                int removed = 0;
                for (Map<String, Object> p : grid) {
                    long id = ((Number) p.get("permission_id")).longValue();
                    boolean has = Boolean.TRUE.equals(p.get("granted"));
                    boolean want = wanted.contains(id);
                    if (want && !has) {
                        roles.grant(roleId, id);
                        added++;
                    } else if (!want && has) {
                        roles.revoke(roleId, id);
                        removed++;
                    }
                }
                if (added == 0 && removed == 0) {
                    return "No changes: the permissions were already set that way.";
                }
                return "Permissions saved: " + added + " added, " + removed + " removed.";
            });
            return new Result(true, message);
        } catch (Refused e) {
            return new Result(false, e.getMessage());
        }
    }

    /** Returns a problem with the requested permission set, or null when it is acceptable. */
    static String checkPermissions(String roleName, Set<Long> wanted, List<Map<String, Object>> grid) {
        Set<Long> known = new HashSet<>();
        List<String> wantedCodes = new ArrayList<>();
        for (Map<String, Object> p : grid) {
            long id = ((Number) p.get("permission_id")).longValue();
            known.add(id);
            if (wanted.contains(id)) {
                wantedCodes.add((String) p.get("permission_code"));
                if (Boolean.TRUE.equals(p.get("is_admin_only")) && !Boolean.TRUE.equals(p.get("granted"))) {
                    return "\"" + p.get("permission_code") + "\" is for administrators only and cannot be given to this role.";
                }
            }
        }
        if (!known.containsAll(wanted)) {
            return "One of the permissions you chose does not exist.";
        }
        String core = CORE.get(roleName);
        if (core != null && !wantedCodes.contains(core)) {
            return "\"" + core + "\" cannot be removed: this role needs it to open its own pages.";
        }
        return null;
    }
}
