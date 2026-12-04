package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.ModerationWorkRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.ReportActionService;
import com.hn.heyneighbor.service.ReportActionService.Decision;
import com.hn.heyneighbor.service.ReportActionService.Result;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Community Moderator: reported reviews, reported messages and reported users.
 *   GET  /moderator/queue/{type}                 list (type = review, message or user)
 *   GET  /moderator/queue/{type}/{id}            review one report with the evidence
 *   POST /moderator/queue/{type}/{id}/decision   dismiss, remove, warn, restrict or escalate
 * All paths sit under /moderator, so they need report.view_listing (AccessRules);
 * each action then checks its own permission in ReportActionService.
 */
@SuppressWarnings("SpringMVCViewInspection")
@Controller
public class ModeratorQueueController {

    private static final Map<String, String> TITLES = Map.of(
            "review", "Reported Reviews",
            "message", "Reported Messages",
            "user", "Reported Users");

    private final ModerationWorkRepository work;
    private final ReportActionService actions;

    public ModeratorQueueController(ModerationWorkRepository work, ReportActionService actions) {
        this.work = work;
        this.actions = actions;
    }

    @GetMapping("/moderator/queue/{type}")
    public String list(@PathVariable String type,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "reason", required = false) String reason,
                       RedirectAttributes redirect, Model model) {
        if (!ReportActionService.TYPES.contains(type)) {
            redirect.addFlashAttribute("error", "That kind of report does not exist.");
            return "redirect:/moderator/reports";
        }
        String statusFilter = "all".equals(status) ? "all" : Options.oneOf(status, Options.REPORT_STATUSES);
        String reasonFilter = Options.oneOf(reason, Options.REPORT_REASONS);

        List<Map<String, Object>> rows = work.queue(type, statusFilter, reasonFilter);

        model.addAttribute("pageTitle", TITLES.get(type));
        model.addAttribute("type", type);
        model.addAttribute("rows", rows);
        model.addAttribute("statuses", Options.REPORT_STATUSES);
        model.addAttribute("reasons", Options.REPORT_REASONS);
        model.addAttribute("status", statusFilter);
        model.addAttribute("reason", reasonFilter);
        return "ModeratorQueue";
    }

    @GetMapping("/moderator/queue/{type}/{id}")
    public String detail(@PathVariable String type, @PathVariable long id,
                         RedirectAttributes redirect, Model model) {
        Optional<Map<String, Object>> found = ReportActionService.TYPES.contains(type)
                ? work.findReport(id) : Optional.empty();
        if (found.isEmpty() || !type.equals(found.get().get("report_type"))) {
            redirect.addFlashAttribute("error", "That report does not exist.");
            return "redirect:/moderator/queue/" + (ReportActionService.TYPES.contains(type) ? type : "review");
        }
        Map<String, Object> report = found.get();

        if (!model.containsAttribute("form")) {
            Map<String, String> form = new HashMap<>();
            form.put("action", "");
            form.put("findings", "");
            form.put("message", "");
            form.put("restrictionType", "");
            form.put("days", "7");
            form.put("escalateTo", "");
            model.addAttribute("form", form);
        }

        String reportStatus = (String) report.get("report_status");
        boolean open = "open".equals(reportStatus) || "in_review".equals(reportStatus);
        boolean escalated = "escalated".equals(report.get("case_status"));

        model.addAttribute("pageTitle", "Review " + type + " report");
        model.addAttribute("type", type);
        model.addAttribute("typeTitle", TITLES.get(type));
        model.addAttribute("report", report);
        model.addAttribute("canAct", open && !escalated);
        model.addAttribute("escalated", escalated);
        model.addAttribute("actions", ReportActionService.actionsFor(type));
        model.addAttribute("restrictionTypes", ReportActionService.RESTRICTION_TYPES);
        model.addAttribute("escalateTargets", ReportActionService.ESCALATE_TO);
        model.addAttribute("maxDays", work.settingInt("moderation.max_restriction_days", 90));

        if ("message".equals(type) && report.get("reported_conversation_id") != null) {
            model.addAttribute("thread", work.thread(((Number) report.get("reported_conversation_id")).longValue()));
        }
        if (report.get("subject_user_id") != null) {
            long subjectId = ((Number) report.get("subject_user_id")).longValue();
            model.addAttribute("snapshot", work.userSnapshot(subjectId));
            model.addAttribute("previousReports", work.previousReports(subjectId, id));
            model.addAttribute("previousActions", work.previousActions(subjectId));
            model.addAttribute("restrictions", work.restrictions(subjectId));
            model.addAttribute("ratings", work.recentRatings(subjectId));
            model.addAttribute("listings", work.recentListings(subjectId));
        }
        return "ModeratorQueueDetail";
    }

    @PostMapping("/moderator/queue/{type}/{id}/decision")
    public String decide(@PathVariable String type, @PathVariable long id,
                         @RequestParam(name = "action", required = false) String action,
                         @RequestParam(name = "findings", required = false) String findings,
                         @RequestParam(name = "message", required = false) String message,
                         @RequestParam(name = "restrictionType", required = false) String restrictionType,
                         @RequestParam(name = "days", required = false) String days,
                         @RequestParam(name = "escalateTo", required = false) String escalateTo,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser me = CurrentUser.get(request);
        if (me == null) {
            return "redirect:/login";
        }
        if (!ReportActionService.TYPES.contains(type)) {
            redirect.addFlashAttribute("error", "That kind of report does not exist.");
            return "redirect:/moderator/reports";
        }

        Integer dayCount = null;
        String dayText = Options.text(days);
        if (dayText != null) {
            try {
                dayCount = Integer.valueOf(dayText);
            } catch (NumberFormatException e) {
                dayCount = -1;   // fails validation
            }
        }
        Decision decision = new Decision(
                Options.oneOf(action, ReportActionService.actionsFor(type)),
                Options.text(findings),
                Options.text(message),
                Options.oneOf(restrictionType, ReportActionService.RESTRICTION_TYPES),
                dayCount,
                Options.oneOf(escalateTo, ReportActionService.ESCALATE_TO));

        Result result = actions.decide(me.userId(), type, id, decision);
        if (result.ok()) {
            redirect.addFlashAttribute("message", result.message());
        } else {
            redirect.addFlashAttribute("errors", result.errors().isEmpty() ? List.of(result.message()) : result.errors());
            Map<String, String> form = new HashMap<>();
            form.put("action", text(action));
            form.put("findings", text(findings));
            form.put("message", text(message));
            form.put("restrictionType", text(restrictionType));
            form.put("days", text(days));
            form.put("escalateTo", text(escalateTo));
            redirect.addFlashAttribute("form", form);
        }
        return "redirect:/moderator/queue/" + type + "/" + id;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
