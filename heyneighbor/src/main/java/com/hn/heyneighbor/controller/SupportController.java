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
                support.searchSupportRequests(
                        search,
                        "open"
                )
        );

        return "SupportRequests";
    }

    /*
     * 🏢 Partner Assistance
     */
    @GetMapping("/support/partner-assistance")
    public String partnerAssistance(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "🏢 Partner Assistance"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequestsByType(
                        search,
                        "partner_assistance"
                )
        );

        return "SupportRequests";
    }



    /*
     * ⚖️ Exchange Disputes
     */
    @GetMapping("/support/exchange-disputes")
    public String exchangeDisputes(
            @RequestParam(required = false) String search,
            Model model) {

        model.addAttribute(
                "pageTitle",
                "⚖️ Exchange Disputes"
        );

        model.addAttribute(
                "search",
                search
        );

        model.addAttribute(
                "rows",
                support.searchSupportRequestsByType(
                        search,
                        "dispute"
                )
        );

        return "SupportRequests";
    }


    /*
     * 📊 Support Reports
     */
    @GetMapping("/support/reports")
    public String supportReports(Model model) {

        model.addAttribute(
                "pageTitle",
                "📊 Support Reports"
        );

        model.addAttribute(
                "openCount",
                support.getStatusCount("open")
        );

        model.addAttribute(
                "inProgressCount",
                support.getStatusCount("in_progress")
        );

        model.addAttribute(
                "resolvedCount",
                support.getStatusCount("resolved")
        );

        model.addAttribute(
                "exchangeCount",
                support.getRequestTypeCount("exchange_problem")
        );

        model.addAttribute(
                "accountCount",
                support.getRequestTypeCount("account_problem")
        );

        model.addAttribute(
                "partnerCount",
                support.getRequestTypeCount("partner_assistance")
        );

        model.addAttribute(
                "disputeCount",
                support.getRequestTypeCount("dispute")
        );

        return "SupportReports";
    }




















    @PostMapping("/support/update-status")
    public String updateStatus(
            @RequestParam int supportRequestId,
            @RequestParam String status,
            @RequestParam String priority,
            @RequestParam(required = false) String resolutionSummary,
            @RequestParam(required = false) String recommendedResolution,
            @RequestParam(required = false) Integer escalatedToRoleId,
            @RequestParam(required = false) String escalationReason) {

        support.updateRequest(
                supportRequestId,
                status,
                priority,
                resolutionSummary,
                recommendedResolution,
                escalatedToRoleId,
                escalationReason
        );
        return "redirect:/support/requests";
    }
}