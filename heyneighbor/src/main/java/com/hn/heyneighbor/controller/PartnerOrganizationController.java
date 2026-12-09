package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerOrganizationRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.hn.heyneighbor.service.SignupService;

@Controller
public class PartnerOrganizationController {

    private final PartnerOrganizationRepository repository;

    public PartnerOrganizationController(
            PartnerOrganizationRepository repository) {
        this.repository = repository;
    }

    // Display the partner's organization profile.
    @GetMapping("/partner/organization")
    public String viewOrganization(
            HttpServletRequest request, Model model) {

        SessionUser user = CurrentUser.get(request);

        if (user == null ||
                !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        model.addAttribute("pageTitle", "Organization Profile");
        model.addAttribute("active", "organization");
        model.addAttribute("organization",
                repository.findByOwner(user.userId()));

        return "PartnerOrganization";
    }

    // Validate and save organization profile changes.
    @PostMapping("/partner/organization")
    public String updateOrganization(
            @RequestParam String orgName,
            @RequestParam String orgType,
            @RequestParam(defaultValue = "") String description,
            @RequestParam(defaultValue = "") String servicesOffered,
            @RequestParam(defaultValue = "") String operatingHours,
            @RequestParam(defaultValue = "") String contactEmail,
            @RequestParam(defaultValue = "") String contactPhone,
            @RequestParam(defaultValue = "") String websiteUrl,
            @RequestParam String streetAddress,
            @RequestParam String city,
            @RequestParam String state,
            @RequestParam String postalCode,
            HttpServletRequest request,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null ||
                !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        // Validate required fields and database length limits.
        if (orgName.isBlank() || orgName.length() > 150
                || streetAddress.isBlank() || streetAddress.length() > 200
                || city.isBlank() || city.length() > 100
                || state.isBlank() || state.length() > 50
                || postalCode.isBlank() || postalCode.length() > 10
                || contactEmail.length() > 255
                || contactPhone.length() > 20
                || websiteUrl.length() > 255) {

            redirect.addFlashAttribute("error",
                    "Please enter valid organization information.");

            return "redirect:/partner/organization";
        }

        // Validate the organization type.
        if (!SignupService.ORG_TYPES.contains(orgType)) {
            redirect.addFlashAttribute("error",
                    "Invalid organization type.");

            return "redirect:/partner/organization";
        }

        // Save changes only to the signed-in partner's organization.
        int updated = repository.updateOrganization(
                user.userId(),
                orgName,
                orgType,
                description,
                servicesOffered,
                operatingHours,
                contactEmail,
                contactPhone,
                websiteUrl,
                streetAddress,
                city,
                state,
                postalCode);

        if (updated == 0) {
            redirect.addFlashAttribute("error",
                    "Organization profile could not be updated.");
        } else {
            redirect.addFlashAttribute("success",
                    "Organization profile updated successfully.");
        }

        return "redirect:/partner/organization";
    }
}
