package com.hn.heyneighbor.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountStatusServiceTest {

    @Test
    void pendingAccountCanBeActivated() {
        assertTrue(AccountStatusService.check(1, 5, "pending", "activate", null).isEmpty());
    }

    @Test
    void deactivatedAccountCanBeActivated() {
        assertTrue(AccountStatusService.check(1, 5, "deactivated", "activate", null).isEmpty());
    }

    @Test
    void activeAccountCanBeDeactivatedWithAReason() {
        assertTrue(AccountStatusService.check(1, 5, "active", "deactivate", "Asked to close their account").isEmpty());
    }

    @Test
    void deactivatingNeedsAReason() {
        assertEquals("Enter a reason for deactivating this account.",
                AccountStatusService.check(1, 5, "active", "deactivate", null).orElseThrow());
    }

    @Test
    void administratorCannotDeactivateThemself() {
        assertEquals("You cannot deactivate your own account.",
                AccountStatusService.check(1, 1, "active", "deactivate", "test").orElseThrow());
    }

    @Test
    void reinstatingASuspendedOrBannedAccountNeedsAReason() {
        assertTrue(AccountStatusService.check(1, 5, "suspended", "activate", null).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "banned", "activate", null).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "suspended", "activate", "Appeal accepted").isEmpty());
        assertTrue(AccountStatusService.check(1, 5, "banned", "activate", "Appeal accepted").isEmpty());
    }

    @Test
    void suspendedAccountsCannotBeDeactivated() {
        assertTrue(AccountStatusService.check(1, 5, "suspended", "deactivate", "x").isPresent());
    }

    @Test
    void alreadyActiveCannotBeActivatedAndAlreadyDeactivatedCannotBeDeactivated() {
        assertTrue(AccountStatusService.check(1, 5, "active", "activate", null).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "deactivated", "deactivate", "x").isPresent());
    }

    @Test
    void suspendNeedsAnActiveAccountAndAReason() {
        assertTrue(AccountStatusService.check(1, 5, "active", "suspend", "Three no-shows").isEmpty());
        assertTrue(AccountStatusService.check(1, 5, "active", "suspend", null).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "pending", "suspend", "Reason").isPresent());
    }

    @Test
    void banWorksFromAnyStatusExceptBannedAndNeedsAReason() {
        assertTrue(AccountStatusService.check(1, 5, "suspended", "ban", "Repeated fraud").isEmpty());
        assertTrue(AccountStatusService.check(1, 5, "active", "ban", null).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "banned", "ban", "Again").isPresent());
    }

    @Test
    void administratorsCannotSanctionThemselves() {
        for (String action : new String[]{"deactivate", "suspend", "ban"}) {
            assertTrue(AccountStatusService.check(7, 7, "active", action, "Reason").isPresent(), action);
        }
    }

    @Test
    void unknownActionAndOverlongReasonAreRefused() {
        assertTrue(AccountStatusService.check(1, 5, "active", "delete", null).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "pending", "activate", "x".repeat(501)).isPresent());
        assertTrue(AccountStatusService.check(1, 5, "active", "ban", "x".repeat(501)).isPresent());
        assertEquals("banned", AccountStatusService.targetStatus("ban"));
        assertEquals("suspended", AccountStatusService.targetStatus("suspend"));
    }
}