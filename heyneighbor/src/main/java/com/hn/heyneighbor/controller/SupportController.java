package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.SupportRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class SupportController {

    private final SupportRepository support;

    public SupportController(SupportRepository support) {
        this.support = support;
    }

    @GetMapping("/support/requests")
    public String openRequests(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "Open Support Requests"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequests(
                        search,
                        "open"
                )
        );

        return "SupportRequests";
    }

    @GetMapping("/support/in-progress")
    public String inProgressRequests(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "In Progress Support Requests"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequests(
                        search,
                        "in_progress"
                )
        );

        return "SupportRequests";
    }

    @GetMapping("/support/resolved")
    public String resolvedRequests(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "Resolved Support Requests"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequests(
                        search,
                        "resolved"
                )
        );

        return "SupportRequests";
    }

    /*
     * 🚚 Exchange Assistance
     * request_type = exchange_problem
     */
    @GetMapping("/support/exchange-assistance")
    public String exchangeAssistance(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "🚚 Exchange Assistance"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequestsByType(
                        search,
                        "exchange_problem"
                )
        );

        return "SupportRequests";
    }

    /*
     * 🔐 Account Assistance
     * request_type = account_problem
     */
    @GetMapping("/support/account-assistance")
    public String accountAssistance(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "🔐 Account Assistance"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequestsByType(
                        search,
                        "account_problem"
                )
        );

        return "SupportRequests";
    }

    @PostMapping("/support/update-status")
    public String updateStatus(
            @RequestParam int supportRequestId,
            @RequestParam String status,
            @RequestParam(required = false) String resolutionSummary) {

        support.updateRequest(
                supportRequestId,
                status,
                resolutionSummary
        );

        return "redirect:/support/requests";
    }
}