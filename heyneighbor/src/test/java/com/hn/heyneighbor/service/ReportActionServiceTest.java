package com.hn.heyneighbor.service;

import com.hn.heyneighbor.service.ReportActionService.Decision;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReportActionServiceTest {

    private static final String FINDINGS = "Read the review and checked both accounts.";

    private static Decision d(String action, String message, String type, Integer days, String to) {
        return new Decision(action, FINDINGS, message, type, days, to);
    }

    @Test
    void dismissNeedsOnlyFindings() {
        assertTrue(ReportActionService.validate("review", d("dismiss", null, null, null, null), 90).isEmpty());
    }

    @Test
    void findingsAreAlwaysRequired() {
        Decision none = new Decision("dismiss", null, null, null, null, null);
        assertEquals(1, ReportActionService.validate("review", none, 90).size());
        Decision tooShort = new Decision("dismiss", "ok", null, null, null, null);
        assertEquals(1, ReportActionService.validate("review", tooShort, 90).size());
    }

    @Test
    void userReportsCannotRemoveContent() {
        assertFalse(ReportActionService.actionsFor("user").contains("remove_content"));
        assertTrue(ReportActionService.actionsFor("review").contains("remove_content"));
        assertEquals(1, ReportActionService.validate("user", d("remove_content", null, null, null, null), 90).size());
    }

    @Test
    void warningNeedsItsText() {
        assertEquals(1, ReportActionService.validate("user", d("warn", null, null, null, null), 90).size());
        assertTrue(ReportActionService.validate("user", d("warn", "Please keep messages polite.", null, null, null), 90).isEmpty());
    }

    @Test
    void restrictionNeedsTypeDaysAndReason() {
        assertEquals(3, ReportActionService.validate("user", d("restrict", null, null, null, null), 90).size());
        assertTrue(ReportActionService.validate("user", d("restrict", "No-shows", "no_exchanges", 30, null), 90).isEmpty());
    }

    @Test
    void restrictionLengthIsLimitedBySetting() {
        assertEquals(1, ReportActionService.validate("user", d("restrict", "Why", "no_messages", 91, null), 90).size());
        assertEquals(1, ReportActionService.validate("user", d("restrict", "Why", "no_messages", 0, null), 90).size());
        assertTrue(ReportActionService.validate("user", d("restrict", "Why", "no_messages", 91, null), 120).isEmpty());
    }

    @Test
    void escalationNeedsATargetAndAReason() {
        assertEquals(2, ReportActionService.validate("message", d("escalate", null, null, null, null), 90).size());
        assertTrue(ReportActionService.validate("message", d("escalate", "Possible threat", null, null, "administrator"), 90).isEmpty());
        assertEquals(1, ReportActionService.validate("message", d("escalate", "Reason", null, null, "moderator"), 90).size());
    }

    @Test
    void eachActionNeedsItsOwnPermission() {
        assertEquals("review.remove", ReportActionService.permissionFor("review", "remove_content"));
        assertEquals("message.remove", ReportActionService.permissionFor("message", "remove_content"));
        assertEquals("user.warn", ReportActionService.permissionFor("user", "warn"));
        assertEquals("restriction.apply", ReportActionService.permissionFor("user", "restrict"));
        assertEquals("report.escalate", ReportActionService.permissionFor("user", "escalate"));
        assertNull(ReportActionService.permissionFor("user", "dismiss"));
    }
}