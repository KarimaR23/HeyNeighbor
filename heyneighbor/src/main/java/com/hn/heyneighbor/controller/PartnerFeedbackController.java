package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerFeedbackRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PartnerFeedbackController {

    private final PartnerFeedbackRepository feedback;

    public PartnerFeedbackController(PartnerFeedbackRepository feedback) {
        this.feedback = feedback;
    }

    /** Display feedback received by the partner's organization. */
    @GetMapping("/partner/feedback")
    public String viewFeedback(HttpServletRequest request, Model model) {

        SessionUser user = CurrentUser.get(request);

        // Restrict access to Community Partners.
        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        model.addAttribute("pageTitle", "Community Feedback");
        model.addAttribute("active", "feedback");

        // Retrieve feedback belonging to the signed-in partner.
        model.addAttribute("feedback",
                feedback.feedbackForOwner(user.userId()));

        return "PartnerFeedback";
    }
}