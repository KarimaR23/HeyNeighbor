package com.hn.heyneighbor.service;

import com.hn.heyneighbor.service.StaffAdminService.NewStaff;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The administrator rules that need no database: roles, partners and staff. */
class AdminRulesTest {

    // ---- roles
    @Test
    void roleChangeRules() {
        assertTrue(RoleAdminService.checkAssign(1, 2, "community_user", "moderator", true, 2, true).isEmpty());
        assertTrue(RoleAdminService.checkAssign(1, 1, "administrator", "moderator", true, 2, true).isPresent());
        assertTrue(RoleAdminService.checkAssign(1, 2, "moderator", "moderator", true, 2, true).isPresent());
        assertTrue(RoleAdminService.checkAssign(1, 2, "community_user", "community_partner", true, 2, true).isPresent());
        assertTrue(RoleAdminService.checkAssign(1, 2, "community_partner", "community_user", true, 2, true).isPresent());
        assertTrue(RoleAdminService.checkAssign(1, 2, "administrator", "moderator", true, 1, true).isPresent());
        assertTrue(RoleAdminService.checkAssign(1, 2, "community_user", "wizard", false, 2, true).isPresent());
    }

    private static Map<String, Object> perm(long id, String code, boolean adminOnly, boolean granted) {
        return Map.of("permission_id", id, "permission_code", code, "is_admin_only", adminOnly, "granted", granted);
    }

    @Test
    void permissionRules() {
        List<Map<String, Object>> grid = List.of(
                perm(1, "report.view_listing", false, true),
                perm(2, "restriction.apply", false, true),
                perm(3, "listing.hide", false, false),
                perm(4, "role.change", true, false));
        assertNull(RoleAdminService.checkPermissions("moderator", Set.of(1L, 3L), grid));
        assertNotNull(RoleAdminService.checkPermissions("moderator", Set.of(2L), grid));        // loses its core permission
        assertNotNull(RoleAdminService.checkPermissions("moderator", Set.of(1L, 4L), grid));    // admin-only
        assertNotNull(RoleAdminService.checkPermissions("moderator", Set.of(1L, 99L), grid));   // unknown id
    }

    // ---- partners
    @Test
    void partnerRules() {
        assertTrue(PartnerAdminService.check("pending", "approve", null).isEmpty());
        assertTrue(PartnerAdminService.check("rejected", "approve", null).isEmpty());
        assertTrue(PartnerAdminService.check("approved", "approve", null).isPresent());
        assertTrue(PartnerAdminService.check("pending", "reject", null).isPresent());
        assertTrue(PartnerAdminService.check("pending", "reject", "No registration number").isEmpty());
        assertTrue(PartnerAdminService.check("approved", "deactivate", "Closed").isEmpty());
        assertTrue(PartnerAdminService.check("pending", "deactivate", "Closed").isPresent());
        assertTrue(PartnerAdminService.check("deactivated", "reactivate", null).isEmpty());
        assertTrue(PartnerAdminService.check("approved", "reactivate", null).isPresent());
        assertTrue(PartnerAdminService.check("pending", "explode", null).isPresent());
    }

    // ---- staff
    @Test
    void staffRules() {
        assertTrue(StaffAdminService.validate(new NewStaff("Jo Lee", "jo@neighborlink.org", "moderator", "Temp-Pass-123"), 8).isEmpty());
        assertEquals(4, StaffAdminService.validate(new NewStaff(null, null, null, null), 8).size());
        assertEquals(1, StaffAdminService.validate(new NewStaff("Jo", "not-an-email", "moderator", "Temp-Pass-123"), 8).size());
        assertEquals(1, StaffAdminService.validate(new NewStaff("Jo", "jo@x.org", "community_user", "Temp-Pass-123"), 8).size());
        assertEquals(1, StaffAdminService.validate(new NewStaff("Jo", "jo@x.org", "moderator", "short"), 8).size());
    }
}
