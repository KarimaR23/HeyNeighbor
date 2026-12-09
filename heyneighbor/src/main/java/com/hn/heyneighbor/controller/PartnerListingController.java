
package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerListingRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.bind.annotation.PathVariable;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;

/** Community Partner pages for creating organization listings. */
@Controller
public class PartnerListingController {

    private final PartnerListingRepository listings;

    public PartnerListingController(PartnerListingRepository listings) {
        this.listings = listings;
    }


    /** Display listings belonging to the signed-in partner's organization. */
    @GetMapping("/partner/listings")
    public String ourListings(HttpServletRequest request, Model model) {
        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        var organizations = listings.approvedOrganization(user.userId());

        model.addAttribute("pageTitle", "Our Listings");
        model.addAttribute("active", "listings");
        model.addAttribute("organization",
                organizations.isEmpty() ? null : organizations.get(0));
        model.addAttribute("listings",
                listings.listingsForOwner(user.userId()));

        return "PartnerListings";
    }

    /** Display the resource availability edit form. */
    @GetMapping("/partner/listings/edit/{listingId}")
    public String editListing(
            @PathVariable long listingId,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        var listing = listings.findListingForOwner(
                listingId, user.userId());

        if (listing == null) {
            return "error/403";
        }

        // Only approved organizations can manage resources.
        if (listings.approvedOrganization(user.userId()).isEmpty()) {
            redirect.addFlashAttribute("error",
                    "Your organization must be approved to edit listings.");
            return "redirect:/partner/listings";
        }

        // Protect moderated, reserved, and completed listings.
        if (!List.of("active", "inactive", "expired")
                .contains(listing.get("listing_status"))) {
            redirect.addFlashAttribute("error",
                    "This listing cannot be edited.");
            return "redirect:/partner/listings";
        }

        model.addAttribute("pageTitle", "Manage Resource Availability");
        model.addAttribute("active", "listings");
        model.addAttribute("listing", listing);

        return "PartnerEditListing";
    }

    /** Validate and save updated resource availability. */
    @PostMapping("/partner/listings/edit/{listingId}")
    public String updateListing(
            @PathVariable long listingId,
            @RequestParam(required = false) String availabilityNotes,
            @RequestParam(required = false) Integer quantityAvailable,
            @RequestParam(required = false) String availableFrom,
            @RequestParam(required = false) String eligibilityInfo,
            @RequestParam String listingStatus,
            @RequestParam(required = false) String expiresAt,
            @RequestParam String originalUpdatedAt,
            HttpServletRequest request,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        var listing = listings.findListingForOwner(
                listingId, user.userId());

        if (listing == null) {
            return "error/403";
        }

        String editPage = "redirect:/partner/listings/edit/" + listingId;

        // Validate the requested listing status.
        if (!List.of("active", "inactive", "expired")
                .contains(listingStatus)) {
            redirect.addFlashAttribute("error",
                    "Please select a valid listing status.");
            return editPage;
        }

        // Quantity cannot be negative.
        if (quantityAvailable != null && quantityAvailable < 0) {
            redirect.addFlashAttribute("error",
                    "Quantity cannot be negative.");
            return editPage;
        }

        // Convert submitted dates into timestamps.
        OffsetDateTime start = null;
        OffsetDateTime expiration = null;

        try {
            if (availableFrom != null && !availableFrom.isBlank()) {
                start = OffsetDateTime.parse(availableFrom);
            }

            if (expiresAt != null && !expiresAt.isBlank()) {
                expiration = OffsetDateTime.parse(expiresAt);
            }
        } catch (DateTimeParseException e) {
            redirect.addFlashAttribute("error",
                    "Please enter valid availability and expiration dates.");
            return editPage;
        }

        // Expiration must occur after the availability start.
        if (start != null && expiration != null
                && !expiration.isAfter(start)) {
            redirect.addFlashAttribute("error",
                    "Expiration must be after the availability start.");
            return editPage;
        }

        // An expired resource cannot be published as active.
        if ("active".equals(listingStatus)
                && expiration != null
                && !expiration.isAfter(OffsetDateTime.now())) {
            redirect.addFlashAttribute("error",
                    "An active listing cannot have a past expiration date.");
            return editPage;
        }

        // Convert the original listing timestamp to detect outdated edits.
        OffsetDateTime originalTimestamp;

        try {
            originalTimestamp = OffsetDateTime.parse(originalUpdatedAt);
        } catch (DateTimeParseException e) {
            redirect.addFlashAttribute("error",
                    "Invalid listing timestamp. Please reopen the editing form.");
            return "redirect:/partner/listings/edit/" + listingId;
        }

        // Save the updated resource information.
        int updated = listings.updateListingAvailability(
                listingId,
                user.userId(),
                availabilityNotes,
                quantityAvailable,
                start,
                eligibilityInfo,
                listingStatus,
                expiration,
                originalTimestamp
        );

        if (updated == 0) {
            redirect.addFlashAttribute("error",
                    "This listing cannot be updated.");
            return "redirect:/partner/listings";
        }

        redirect.addFlashAttribute("success",
                "Resource availability updated successfully!");

        return "redirect:/partner/listings";
    }

    /** Display the Community Partner listing form. */
    @GetMapping("/partner/listings/new")
    public String newListing(HttpServletRequest request, Model model) {
        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        var organizations = listings.approvedOrganization(user.userId());

        model.addAttribute("pageTitle", "Create Organization Listing");
        model.addAttribute("active", "listings");
        model.addAttribute("categories",
                ListingStyle.decorateCategories(listings.categories()));
        model.addAttribute("fulfillmentMethods", listings.fulfillmentMethods());
        model.addAttribute("organization",
                organizations.isEmpty() ? null : organizations.get(0));

        return "PartnerCreateListing";
    }

    /** Validate and publish a Community Partner listing. */
    @PostMapping("/partner/listings/new")
    public String createListing(
            @RequestParam String title,
            @RequestParam String description,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer fulfillmentMethodId,
            @RequestParam String listingType,
            @RequestParam String offeringKind,
            @RequestParam(required = false) String tradeWanted,
            @RequestParam(required = false) Integer quantityAvailable,
            @RequestParam(required = false) String pickupDropoffNotes,
            @RequestParam(required = false) String availabilityNotes,
            HttpServletRequest request,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        // Only approved organizations can publish listings.
        if (listings.approvedOrganization(user.userId()).isEmpty()) {
            redirect.addFlashAttribute("error",
                    "Your organization must be approved before posting.");
            return "redirect:/partner/listings/new";
        }

        // Check required text fields.
        if (title == null || title.isBlank()
                || description == null || description.isBlank()
                || title.length() > 150) {
            redirect.addFlashAttribute("error",
                    "Please enter a valid title and description.");
            return "redirect:/partner/listings/new";
        }

        // Validate category and fulfillment method.
        boolean validCategory = categoryId != null
                && listings.categories().stream()
                .anyMatch(c -> categoryId.equals(
                        ((Number) c.get("category_id")).intValue()));

        boolean validMethod = fulfillmentMethodId != null
                && listings.fulfillmentMethods().stream()
                .anyMatch(m -> fulfillmentMethodId.equals(
                        ((Number) m.get("method_id")).intValue()));

        if (!validCategory || !validMethod) {
            redirect.addFlashAttribute("error",
                    "Please select a valid category and fulfillment method.");
            return "redirect:/partner/listings/new";
        }

        // Validate listing type and offering kind.
        if (!List.of("gift", "trade").contains(listingType)
                || !List.of("good", "service").contains(offeringKind)) {
            redirect.addFlashAttribute("error",
                    "Please select a valid listing type.");
            return "redirect:/partner/listings/new";
        }

        // Trades must describe what is wanted in return.
        if ("trade".equals(listingType)
                && (tradeWanted == null || tradeWanted.isBlank())) {
            redirect.addFlashAttribute("error",
                    "Please describe what you want in return.");
            return "redirect:/partner/listings/new";
        }

        if (quantityAvailable != null && quantityAvailable < 1) {
            redirect.addFlashAttribute("error",
                    "Quantity must be at least 1.");
            return "redirect:/partner/listings/new";
        }

        // Check the partner's saved location.
        if (!listings.hasLocation(user.userId())) {
            redirect.addFlashAttribute("error",
                    "Your account needs a saved location before posting.");
            return "redirect:/partner/listings/new";
        }

        // Publish the listing under the approved organization.
        listings.createListing(
                user.userId(),
                categoryId,
                fulfillmentMethodId,
                title.trim(),
                description.trim(),
                listingType,
                offeringKind,
                "trade".equals(listingType) ? tradeWanted.trim() : null,
                quantityAvailable,
                pickupDropoffNotes,
                availabilityNotes
        );

        redirect.addFlashAttribute("success",
                "Your organization listing was published successfully!");

        return "redirect:/partner/listings";
    }
}
