package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerReportRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Set;

@Controller
public class PartnerReportController {

    private final PartnerReportRepository reports;

    private static final Set<String> REASONS = Set.of(
            "harassment",
            "fraud",
            "unsafe",
            "inappropriate",
            "spam",
            "no_show",
            "other"
    );

    public PartnerReportController(PartnerReportRepository reports) {
        this.reports = reports;
    }

    /** Display the partner reporting form. */
    @GetMapping("/partner/reports")
    public String viewReportForm(HttpServletRequest request,
                                 Model model) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        model.addAttribute("pageTitle", "Report a Problem");
        model.addAttribute("active", "reports");

        model.addAttribute("reportableUsers",
                reports.reportableUsers(user.userId()));

        model.addAttribute("reportableExchanges",
                reports.reportableExchanges(user.userId()));

        return "PartnerReport";
    }

    /** Validate and submit a user or exchange report. */
    @PostMapping("/partner/reports")
    public String submitReport(
            @RequestParam String reportType,
            @RequestParam(required = false) Long reportedUserId,
            @RequestParam(required = false) Long exchangeId,
            @RequestParam String reason,
            @RequestParam(required = false) String description,
            HttpServletRequest request,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        // Validate the report type.
        if (!Set.of("user", "exchange").contains(reportType)) {
            redirect.addFlashAttribute("error", "Invalid report type.");
            return "redirect:/partner/reports";
        }

        // Validate the selected reason.
        if (!REASONS.contains(reason)) {
            redirect.addFlashAttribute("error", "Invalid report reason.");
            return "redirect:/partner/reports";
        }

        description = description == null ? "" : description.trim();

        if (description.isEmpty() || description.length() > 2000) {
            redirect.addFlashAttribute("error",
                    "Enter a description between 1 and 2000 characters.");
            return "redirect:/partner/reports";
        }

        int submitted;

        if ("user".equals(reportType)) {

            if (reportedUserId == null || exchangeId != null
                    || reportedUserId == user.userId()) {
                redirect.addFlashAttribute("error",
                        "Select a valid user to report.");
                return "redirect:/partner/reports";
            }

            submitted = reports.reportUser(
                    user.userId(),
                    reportedUserId,
                    reason,
                    description
            );

        } else {

            if (exchangeId == null || reportedUserId != null) {
                redirect.addFlashAttribute("error",
                        "Select a valid exchange to report.");
                return "redirect:/partner/reports";
            }

            submitted = reports.reportExchange(
                    user.userId(),
                    exchangeId,
                    reason,
                    description
            );
        }

        // Confirm that an authorized report was inserted.
        if (submitted != 1) {
            redirect.addFlashAttribute("error",
                    "This report could not be submitted.");
            return "redirect:/partner/reports";
        }

        redirect.addFlashAttribute("success",
                "Your report was submitted successfully.");

        return "redirect:/partner/reports";
    }
}
