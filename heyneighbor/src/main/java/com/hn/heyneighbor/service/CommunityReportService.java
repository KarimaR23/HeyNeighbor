package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.CommunityReportRepository;
import com.hn.heyneighbor.repository.MessageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Community User: Report Problem. Works out what is being reported, checks the person may report it,
 * and forwards it: listings, users, messages and reviews to Community Moderators, exchanges to Support Coordinators.
 */
@Service
public class CommunityReportService {

    public static final List<String> TYPES = List.of("listing", "user", "message", "review", "exchange");
    public static final List<String> REASONS = List.of("harassment", "fraud", "unsafe", "inappropriate", "spam", "no_show", "other");
    static final int DESCRIPTION_MAX = 1000;

    /** The thing being reported, as the form shows it. */
    public record Target(String type, Long listingId, Long userId, Long conversationId, Integer messageNumber,
                         Long reviewId, Long exchangeId, String summary, String subjectName) {
        // JavaBean-style getters so Thymeleaf expressions such as ${target.type} always resolve (as in NavItem)
        public String getType() { return type; }
        public Long getListingId() { return listingId; }
        public Long getUserId() { return userId; }
        public Long getConversationId() { return conversationId; }
        public Integer getMessageNumber() { return messageNumber; }
        public Long getReviewId() { return reviewId; }
        public Long getExchangeId() { return exchangeId; }
        public String getSummary() { return summary; }
        public String getSubjectName() { return subjectName; }
    }

    public record Result(long reportId, List<String> errors) {
        public boolean ok() { return errors.isEmpty(); }
    }

    private final CommunityReportRepository reports;
    private final MessageRepository messages;

    public CommunityReportService(CommunityReportRepository reports, MessageRepository messages) {
        this.reports = reports;
        this.messages = messages;
    }

    /** Looks up what is being reported. Empty when it does not exist or this user may not report it. */
    public Optional<Target> target(long reporterId, String type, Long id, Integer messageNumber) {
        if (type == null || id == null) return Optional.empty();
        return switch (type) {
            case "listing" -> reports.listingTarget(id, reporterId).map(t -> new Target(type, id, null, null, null, null, null,
                    "Listing: " + t.get("title"), (String) t.get("subject_name")));
            case "user" -> reports.userTarget(id, reporterId).map(t -> new Target(type, null, id, null, null, null, null,
                    "Person: " + t.get("subject_name"), (String) t.get("subject_name")));
            case "review" -> reports.reviewTarget(id, reporterId).map(t -> new Target(type, null, null, null, null, id, null,
                    "Review (" + t.get("overall_rating") + "★)" + (t.get("comment") != null ? ": \"" + t.get("comment") + "\"" : ""),
                    (String) t.get("subject_name")));
            case "exchange" -> reports.exchangeTarget(id, reporterId).map(t -> new Target(type, null, null, null, null, null, id,
                    "Exchange for \"" + t.get("title") + "\" with " + t.get("subject_name"), (String) t.get("subject_name")));
            case "message" -> {
                if (messageNumber == null) yield Optional.empty();
                Optional<Map<String, Object>> m = messages.message(id, messageNumber, reporterId);
                if (m.isEmpty() || ((Number) m.get().get("sender_id")).longValue() == reporterId) yield Optional.empty();
                yield Optional.of(new Target(type, null, null, id, messageNumber, null, null,
                        "Message from " + m.get().get("sender_name") + ": \"" + m.get().get("text") + "\"",
                        (String) m.get().get("sender_name")));
            }
            default -> Optional.empty();
        };
    }

    @Transactional
    public Result submit(long reporterId, Target t, String reason, String description) {
        List<String> errors = new ArrayList<>();
        if (reason == null || !REASONS.contains(reason)) errors.add("Choose a reason.");
        if ("no_show".equals(reason) && !"exchange".equals(t.type())) {
            errors.add("\"Didn't show up\" only applies to an exchange.");
        }
        if (("other".equals(reason) || "exchange".equals(t.type())) && description == null) {
            errors.add("Describe what happened.");
        }
        if (description != null && description.length() > DESCRIPTION_MAX) {
            errors.add("The description must be " + DESCRIPTION_MAX + " characters or fewer.");
        }
        if (!errors.isEmpty()) return new Result(0, errors);

        if (reports.hasOpenReport(reporterId, t.type(), t.listingId(), t.userId(), t.conversationId(),
                t.messageNumber(), t.reviewId(), t.exchangeId())) {
            return new Result(0, List.of("You already reported this. A team member is reviewing it."));
        }

        boolean exchange = "exchange".equals(t.type());
        long reportId = reports.create(reporterId, t.type(), t.listingId(), t.userId(), t.conversationId(),
                t.messageNumber(), t.reviewId(), t.exchangeId(), exchange ? "support_coordinator" : "moderator",
                reason, description);
        if (exchange) {
            Map<String, Object> x = reports.exchangeTarget(t.exchangeId(), reporterId).orElseThrow();
            String subject = "Exchange problem: " + x.get("title");
            reports.createExchangeSupportRequest(reporterId, t.exchangeId(), ((Number) x.get("listing_id")).longValue(),
                    subject.length() > 150 ? subject.substring(0, 150) : subject, description,
                    "no_show".equals(reason) ? "no_show" : "other",
                    "unsafe".equals(reason) || "harassment".equals(reason) ? "high" : "normal");
        }
        return new Result(reportId, List.of());
    }
}
