package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerHistoryRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PartnerHistoryController {

    private final PartnerHistoryRepository history;

    public PartnerHistoryController(PartnerHistoryRepository history) {
        this.history = history;
    }

    /** Display the partner's distribution and service history. */
    @GetMapping("/partner/history")
    public String viewHistory(HttpServletRequest request, Model model) {

        SessionUser user = CurrentUser.get(request);

        // Restrict access to Community Partners.
        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        model.addAttribute("pageTitle", "Distribution and Service History");
        model.addAttribute("active", "history");

        // Retrieve historical records belonging to the partner.
        model.addAttribute("listingHistory",
                history.listingHistory(user.userId()));

        model.addAttribute("distributionHistory",
                history.distributionHistory(user.userId()));

        return "PartnerHistory";
    }
}