package com.hn.heyneighbor.controller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Platform content and system settings rules that need no database. */
class AdminControllerRulesTest {

    @Test
    void contentStatusChanges() {
        assertEquals("hidden", AdminContentController.nextStatus("listings", "hide", "active"));
        assertNull(AdminContentController.nextStatus("listings", "hide", "hidden"));
        assertNull(AdminContentController.nextStatus("listings", "hide", "completed"));
        assertEquals("removed", AdminContentController.nextStatus("reviews", "remove", "visible"));
        assertNull(AdminContentController.nextStatus("reviews", "remove", "removed"));
        assertEquals("active", AdminContentController.nextStatus("listings", "restore", "removed"));
        assertEquals("visible", AdminContentController.nextStatus("reviews", "restore", "hidden"));
        assertNull(AdminContentController.nextStatus("listings", "restore", "active"));
    }

    @Test
    void contentActionsNeedAReason() {
        assertNull(AdminContentController.checkReason("hide", "Spam"));
        assertNotNull(AdminContentController.checkReason("hide", null));
        assertNotNull(AdminContentController.checkReason("explode", "Spam"));
        assertNotNull(AdminContentController.checkReason("remove", "x".repeat(501)));
    }

    @Test
    void settingValuesAreCheckedByType() {
        assertNull(AdminSettingsController.validate("search.max_radius_miles", "integer", "75"));
        assertNotNull(AdminSettingsController.validate("search.max_radius_miles", "integer", "0"));
        assertNotNull(AdminSettingsController.validate("search.max_radius_miles", "integer", "abc"));
        assertNotNull(AdminSettingsController.validate("search.max_radius_miles", "integer", null));
        assertNull(AdminSettingsController.validate("account.require_email_verification", "boolean", "true"));
        assertNotNull(AdminSettingsController.validate("account.require_email_verification", "boolean", "yes"));
        assertNull(AdminSettingsController.validate("listing.default_status", "string", "inactive"));
        assertNotNull(AdminSettingsController.validate("listing.default_status", "string", "removed"));
    }

    @Test
    void defaultRadiusNeverExceedsMaximum() {
        assertNotNull(AdminSettingsController.crossCheck("search.default_radius_miles", "60", "50", "10"));
        assertNull(AdminSettingsController.crossCheck("search.default_radius_miles", "40", "50", "10"));
        assertNotNull(AdminSettingsController.crossCheck("search.max_radius_miles", "5", "50", "10"));
        assertNull(AdminSettingsController.crossCheck("listing.max_photos", "5", "50", "10"));
    }
}
