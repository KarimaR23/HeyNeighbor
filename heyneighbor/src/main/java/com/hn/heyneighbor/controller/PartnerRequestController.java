package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerRequestRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Community Partner: view requests for their own organization's listings. */
@Controller
public class PartnerRequestController {
    private final PartnerRequestRepository repository;

    public PartnerRequestController(PartnerRequestRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/partner/requests")
    public String requests(HttpServletRequest request, Model model) {
        SessionUser user = CurrentUser.get(request);
        // Additional role check: do not rely on hiding navigation links.
        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        var organizations = repository.organizationForOwner(user.userId());
        model.addAttribute("pageTitle", "Organization Requests");
        model.addAttribute("organization", organizations.isEmpty() ? null : organizations.get(0));
        model.addAttribute("requests", repository.requestsForOwner(user.userId()));
        return "PartnerRequests";
    }

    @PostMapping("/partner/requests/manage/approve")
    public String approveRequest(
            @RequestParam long requestId,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        try {
            repository.approveRequest(requestId, user.userId());

            redirectAttributes.addFlashAttribute(
                    "success", "Request approved and resources reserved.");

        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }

        return "redirect:/partner/requests";
    }

    @PostMapping("/partner/requests/manage/decline")
    public String declineRequest(
            @RequestParam long requestId,
            @RequestParam(required = false) String declineReason,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        try {
            repository.declineRequest(
                    requestId, user.userId(), declineReason);

            redirectAttributes.addFlashAttribute(
                    "success", "Request declined successfully.");

        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }

        return "redirect:/partner/requests";
    }

    @PostMapping("/partner/requests/manage/fulfill")
    public String fulfillRequest(
            @RequestParam long requestId,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        try {
            repository.fulfillRequest(requestId, user.userId());

            redirectAttributes.addFlashAttribute(
                    "success", "Request fulfilled successfully.");

        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }

        return "redirect:/partner/requests";
    }

}
