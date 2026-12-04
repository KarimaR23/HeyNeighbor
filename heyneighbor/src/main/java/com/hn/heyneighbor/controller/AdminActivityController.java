package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.ActivityRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** Administrator: Monitor System Activity. Needs activity. View (AccessRules). */
@Controller
public class AdminActivityController {

    static final List<Integer> PERIODS = List.of(1, 7, 30, 90);

    private final ActivityRepository activity;

    public AdminActivityController(ActivityRepository activity) {
        this.activity = activity;
    }

    @GetMapping("/admin/activity")
    public String page(@RequestParam(name = "days", required = false) Integer days, Model model) {
        int period = days != null && PERIODS.contains(days) ? days : 7;
        model.addAttribute("pageTitle", "System Activity");
        model.addAttribute("days", period);
        model.addAttribute("periods", PERIODS);
        model.addAttribute("s", activity.summary(period));
        model.addAttribute("accounts", activity.recentAccounts());
        model.addAttribute("listings", activity.recentListings());
        model.addAttribute("exchanges", activity.recentExchanges());
        model.addAttribute("supportCases", activity.recentSupportCases());
        model.addAttribute("moderationCases", activity.recentModerationCases());
        model.addAttribute("escalations", activity.escalations());
        return "AdminActivity";
    }
}