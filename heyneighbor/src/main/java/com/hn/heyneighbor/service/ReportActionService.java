package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.ModerationWorkRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Community Moderator: act on a reported review, message or user.
 * <p>
 * Actions
 * <ul>
 *   <li>dismiss        - nothing wrong was found; the report is dismissed</li>
 *   <li>remove_content - remove the reported review or message (not for user reports)</li>
 *   <li>warn           - send the person a formal warning</li>
 *   <li>restrict       - temporarily stop the person from posting listings, sending messages or joining exchanges</li>
 *   <li>escalate       - pass the matter to a Support Coordinator or an Administrator</li>
 * </ul>
 * Staff accounts and administrators are never warned or restricted by a moderator: escalate instead.
 * Every decision needs written findings, so the moderator has to look at the evidence first.
 */
@SuppressWarnings("ALL")
@Service
public class ReportActionService {

    public static final List<String> TYPES = List.of("review", "message", "user");
    public static final List<String> RESTRICTION_TYPES = List.of("no_listings", "no_messages", "no_exchanges");
    public static final List<String> ESCALATE_TO = List.of("support_coordinator", "administrator");
    static final Set<String> STAFF_ROLES = Set.of("moderator", "support_coordinator", "administrator");
    static final int TEXT_MAX = 2000;
    static final int DEFAULT_MAX_DAYS = 90;

    /** What the moderator typed. Blank text is already null. */
    public record Decision(String action, String findings, String message,
                           String restrictionType, Integer days, String escalateTo) {}

    /** What happened, in words the page can show. */
    public record Result(boolean ok, String message, List<String> errors) {
        static Result done(String message) { return new Result(true, message, List.of()); }
        static Result failed(String message) { return new Result(false, message, List.of()); }
        static Result invalid(List<String> errors) { return new Result(false, null, errors); }
    }

    /** Thrown inside the transaction so that everything is undone. */
    private static class Refused extends RuntimeException {
        Refused(String message) { super(message); }
    }

    private final ModerationWorkRepository work;
    private final TransactionTemplate transaction;

    public ReportActionService(ModerationWorkRepository work, TransactionTemplate transaction) {
        this.work = work;
        this.transaction = transaction;
    }

    public static List<String> actionsFor(String type) {
        return "user".equals(type)
                ? List.of("dismiss", "warn", "restrict", "escalate")
                : List.of("dismiss", "remove_content", "warn", "restrict", "escalate");
    }

    public Result decide(long moderatorId, String type, long reportId, Decision d) {
        int maxDays = work.settingInt("moderation.max_restriction_days", DEFAULT_MAX_DAYS);
        List<String> errors = validate(type, d, maxDays);
        if (!errors.isEmpty()) {
            return Result.invalid(errors);
        }
        String needed = permissionFor(type, d.action());
        if (needed != null && !work.hasPermission(moderatorId, needed)) {
            return Result.failed("Your role is not allowed to do that.");
        }
        try {
            String message = transaction.execute(status -> apply(moderatorId, type, reportId, d));
            return Result.done(message);
        } catch (Refused e) {
            return Result.failed(e.getMessage());
        }
    }

    private String apply(long moderatorId, String type, long reportId, Decision d) {
        Map<String, Object> report = work.findReport(reportId)
                .orElseThrow(() -> new Refused("That report no longer exists."));
        if (!type.equals(report.get("report_type"))) {
            throw new Refused("That report is not a reported " + type + ".");
        }
        String reportStatus = (String) report.get("report_status");
        if (!"open".equals(reportStatus) && !"in_review".equals(reportStatus)) {
            throw new Refused("This report has already been decided.");
        }
        if ("escalated".equals(report.get("case_status"))) {
            throw new Refused("This report was already escalated to " + label((String) report.get("escalated_to")) + ".");
        }

        Long subjectId = report.get("subject_user_id") == null ? null : ((Number) report.get("subject_user_id")).longValue();
        String subjectRole = (String) report.get("subject_role");
        String subjectName = (String) report.get("subject_name");
        long reporterRow = work.reporterId(reportId);

        if (("warn".equals(d.action()) || "restrict".equals(d.action())) ) {
            if (subjectId == null) {
                throw new Refused("The person behind this report no longer exists.");
            }
            if (subjectId == moderatorId) {
                throw new Refused("You cannot take action against your own account.");
            }
            if (STAFF_ROLES.contains(subjectRole)) {
                throw new Refused("Staff accounts can only be handled by an Administrator. Escalate this report instead.");
            }
        }

        Long reviewId = number(report.get("reported_review_id"));
        Long conversationId = number(report.get("reported_conversation_id"));
        Integer messageNumber = report.get("reported_message_number") == null
                ? null : ((Number) report.get("reported_message_number")).intValue();

        long caseId = work.ensureCase(reportId, moderatorId, subjectId, caseTitle(reportId, type, subjectName),
                reviewId, conversationId, messageNumber);

        switch (d.action()) {
            case "dismiss" -> {
                work.recordDecision(caseId, "closed", d.findings(), d.message(), "no_action", true);
                closeReport(reportId, "dismissed");
                work.notifyUser(reporterRow, "Your report was reviewed",
                        "A moderator reviewed your report and found nothing that breaks the rules.", reportId);
                return "Report dismissed. No action was taken.";
            }
            case "remove_content" -> {
                if (("review".equals(type) && reviewId == null)
                        || ("message".equals(type) && (conversationId == null || messageNumber == null))) {
                    throw new Refused("The reported " + type + " no longer exists.");
                }
                if ("review".equals(type)) {
                    if (work.removeReview(reviewId) == 0) {
                        throw new Refused("That review was already removed.");
                    }
                } else if (work.removeMessage(conversationId, messageNumber) == 0) {
                    throw new Refused("That message was already removed or no longer exists.");
                }
                String action = "review".equals(type) ? "review_removed" : "message_removed";
                work.recordDecision(caseId, "closed", d.findings(), d.message(), action, true);
                closeReport(reportId, "resolved");
                if (subjectId != null) {
                    work.notifyUser(subjectId, "Content removed by a moderator",
                            "Your " + type + " was removed because it broke the community rules."
                                    + (d.message() == null ? "" : " Note from the moderator: " + d.message()), reportId);
                }
                work.notifyUser(reporterRow, "Your report was reviewed",
                        "A moderator removed the " + type + " you reported. Thank you for helping.", reportId);
                return "The " + type + " was removed and the report is resolved.";
            }
            case "warn" -> {
                work.recordDecision(caseId, "closed", d.findings(), d.message(), "warning", true);
                closeReport(reportId, "resolved");
                work.notifyUser(subjectId, "Warning from a moderator", d.message(), reportId);
                work.notifyUser(reporterRow, "Your report was reviewed",
                        "A moderator reviewed your report and sent a warning.", reportId);
                return "Warning sent to " + subjectName + ". The report is resolved.";
            }
            case "restrict" -> {
                work.addRestriction(caseId, subjectId, moderatorId, d.restrictionType(), d.message(), d.days());
                work.recordDecision(caseId, "closed", d.findings(), d.message(), "restriction_applied", true);
                closeReport(reportId, "resolved");
                work.notifyUser(subjectId, "Your account is temporarily restricted",
                        restrictionText(d.restrictionType()) + " for " + d.days() + " day(s). Reason: " + d.message(),
                        reportId);
                work.notifyUser(reporterRow, "Your report was reviewed",
                        "A moderator reviewed your report and restricted the account.", reportId);
                return subjectName + " is restricted (" + restrictionText(d.restrictionType()).toLowerCase()
                        + ") for " + d.days() + " day(s). The report is resolved.";
            }
            case "escalate" -> {
                work.recordEscalation(caseId, d.findings(), d.escalateTo(), d.message());
                if (work.routeReport(reportId, d.escalateTo()) == 0) {
                    throw new Refused("This report has already been decided.");
                }
                if ("support_coordinator".equals(d.escalateTo())) {
                    work.openSupportRequest(moderatorId,
                            ("Escalated report #" + reportId + " (" + type + ")"),
                            "A moderator escalated this report. Case #" + caseId + ". Reason: " + d.message()
                                    + " Findings: " + d.findings(),
                            "high");
                }
                return "Report escalated to the " + label(d.escalateTo()) + ".";
            }
            default -> throw new Refused("Unknown action.");
        }
    }

    private void closeReport(long reportId, String status) {
        if (work.closeReport(reportId, status) == 0) {
            throw new Refused("This report has already been decided.");
        }
    }

    // ------------------------------------------------------------------ rules that need no database

    /** The extra permission an action needs on top of seeing the queue. Null when none. */
    static String permissionFor(String type, String action) {
        if (action == null) {
            return null;
        }
        return switch (action) {
            case "remove_content" -> "review".equals(type) ? "review.remove" : "message.remove";
            case "warn" -> "user.warn";
            case "restrict" -> "restriction.apply";
            case "escalate" -> "report.escalate";
            default -> null;
        };
    }

    /** Every problem with what the moderator typed. Empty means it can be saved. */
    static List<String> validate(String type, Decision d, int maxDays) {
        List<String> errors = new ArrayList<>();
        if (!TYPES.contains(type)) {
            errors.add("Unknown kind of report.");
            return errors;
        }
        if (d.action() == null || !actionsFor(type).contains(d.action())) {
            errors.add("Choose one of the listed actions.");
            return errors;
        }
        if (d.findings() == null || d.findings().length() < 10) {
            errors.add("Write your findings (at least 10 characters): what you checked and what you found.");
        } else if (d.findings().length() > TEXT_MAX) {
            errors.add("Findings must be " + TEXT_MAX + " characters or fewer.");
        }
        if (d.message() != null && d.message().length() > TEXT_MAX) {
            errors.add("The message must be " + TEXT_MAX + " characters or fewer.");
        }
        switch (d.action()) {
            case "warn" -> {
                if (d.message() == null) {
                    errors.add("Write the warning the person will receive.");
                }
            }
            case "restrict" -> {
                if (d.restrictionType() == null || !RESTRICTION_TYPES.contains(d.restrictionType())) {
                    errors.add("Choose what the person is restricted from doing.");
                }
                if (d.days() == null || d.days() < 1 || d.days() > maxDays) {
                    errors.add("Choose a restriction length from 1 to " + maxDays + " days.");
                }
                if (d.message() == null) {
                    errors.add("Write the reason for the restriction. The person will see it.");
                }
            }
            case "escalate" -> {
                if (d.escalateTo() == null || !ESCALATE_TO.contains(d.escalateTo())) {
                    errors.add("Choose who to escalate to.");
                }
                if (d.message() == null) {
                    errors.add("Write why this is outside your authority.");
                }
            }
            default -> { }
        }
        return errors;
    }

    static String caseTitle(long reportId, String type, String subjectName) {
        String title = "Report #" + reportId + " (" + type + ")" + (subjectName == null ? "" : ": " + subjectName);
        return title.length() <= 150 ? title : title.substring(0, 147) + "...";
    }

    static String restrictionText(String type) {
        return switch (type == null ? "" : type) {
            case "no_listings" -> "You cannot create listings";
            case "no_messages" -> "You cannot send messages";
            case "no_exchanges" -> "You cannot take part in exchanges";
            default -> "Restricted";
        };
    }

    static String label(String role) {
        return "support_coordinator".equals(role) ? "Support Coordinator"
                : "administrator".equals(role) ? "Administrator" : String.valueOf(role);
    }

    private static Long number(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }
}