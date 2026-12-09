package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.CommunityListingRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.ListingPhotoStorage;
import com.hn.heyneighbor.service.ListingService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Community User: Manage Personal Listings. View active and previous listings, edit, deactivate,
 * reactivate, reserve, mark available again, or remove. /community/my/listings needs listing.edit_own.
 */
@Controller
public class CommunityMyListingsController {

    private static final List<String> OPEN = List.of("active", "reserved");
    private static final List<String> CLOSED = List.of("completed", "inactive", "expired", "removed", "hidden");

    private final CommunityListingRepository listings;
    private final ListingService listingService;

    public CommunityMyListingsController(CommunityListingRepository listings, ListingService listingService) {
        this.listings = listings;
        this.listingService = listingService;
    }

    @GetMapping("/community/my/listings")
    public String myListings(@RequestParam(name = "show", required = false) String show,
                             HttpServletRequest request, Model model) {
        SessionUser user = user(request);
        List<Map<String, Object>> all = ListingStyle.decorate(listings.ownerListings(user.userId()));
        String tab = "closed".equals(show) ? "closed" : "open";
        List<String> wanted = "closed".equals(tab) ? CLOSED : OPEN;

        model.addAttribute("pageTitle", "My Listings");
        model.addAttribute("active", "/community/my/listings");
        model.addAttribute("tab", tab);
        model.addAttribute("rows", all.stream().filter(r -> wanted.contains((String) r.get("listing_status"))).toList());
        model.addAttribute("openCount", all.stream().filter(r -> OPEN.contains((String) r.get("listing_status"))).count());
        model.addAttribute("closedCount", all.stream().filter(r -> CLOSED.contains((String) r.get("listing_status"))).count());
        model.addAttribute("pendingTotal", all.stream().mapToLong(r -> ((Number) r.get("pending_requests")).longValue()).sum());
        return "CommunityMyListings";
    }

    /**
     * Status changes from the My Listings page:
     * deactivate (active -> inactive), reactivate (inactive/expired -> active), reserve (active -> reserved),
     * release (reserved -> active, only without a reserved exchange), remove (-> removed, only without a reserved exchange).
     */
    @PostMapping("/community/my/listings/{id:\\d+}/status")
    public String changeStatus(@PathVariable long id, @RequestParam(name = "action", required = false) String action,
                               HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser user = user(request);
        int changed = switch (action == null ? "" : action) {
            case "deactivate" -> listings.changeStatus(id, user.userId(), List.of("active"), "inactive", true);
            case "reactivate" -> listings.changeStatus(id, user.userId(), List.of("inactive", "expired"), "active", false);
            case "reserve" -> listings.changeStatus(id, user.userId(), List.of("active"), "reserved", false);
            case "release" -> listings.changeStatus(id, user.userId(), List.of("reserved"), "active", true);
            case "remove" -> listings.changeStatus(id, user.userId(), List.of("active", "inactive", "reserved", "expired"), "removed", true);
            default -> -1;
        };
        if (changed > 0) {
            redirect.addFlashAttribute("notice", switch (action) {
                case "deactivate" -> "Listing deactivated. It no longer shows in the community feed.";
                case "reactivate" -> "Listing is active again.";
                case "reserve" -> "Listing marked reserved.";
                case "release" -> "Listing is available again.";
                default -> "Listing removed.";
            });
        } else {
            redirect.addFlashAttribute("problems", List.of(changed < 0 ? "Choose an action."
                    : "That change is not possible right now. A listing with a reserved exchange must be completed or cancelled in Requests & Exchanges first."));
        }
        // a deactivated or removed listing moves to the Closed tab; everything else stays on Open
        boolean nowClosed = changed > 0 && ("deactivate".equals(action) || "remove".equals(action));
        return "redirect:/community/my/listings" + (nowClosed ? "?show=closed" : "");
    }

    @GetMapping("/community/my/listings/{id:\\d+}/edit")
    public String edit(@PathVariable long id, HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        var found = listings.ownedListing(id, user.userId());
        if (found.isEmpty()) {
            redirect.addFlashAttribute("problems", List.of("That listing could not be found."));
            return "redirect:/community/my/listings";
        }
        Map<String, Object> l = found.get();
        Map<String, String> form = new HashMap<>();
        form.put("offeringKind", text(l.get("offering_kind")));
        form.put("listingType", text(l.get("listing_type")));
        form.put("title", text(l.get("title")));
        form.put("description", text(l.get("description")));
        form.put("categoryId", text(l.get("category_id")));
        form.put("tradeWanted", text(l.get("trade_wanted")));
        form.put("quantity", text(l.get("quantity_available")));
        form.put("quantityUnit", text(l.get("quantity_unit")));
        form.put("fulfillmentMethodId", text(l.get("fulfillment_method_id")));
        form.put("availabilityNotes", text(l.get("availability_notes")));
        form.put("pickupDropoffNotes", text(l.get("pickup_dropoff_notes")));
        return renderEdit(id, user, l, form, null, model);
    }

    @PostMapping("/community/my/listings/{id:\\d+}/edit")
    public String save(@PathVariable long id,
                       @RequestParam(name = "offeringKind", required = false) String offeringKind,
                       @RequestParam(name = "listingType", required = false) String listingType,
                       @RequestParam(name = "title", required = false) String title,
                       @RequestParam(name = "description", required = false) String description,
                       @RequestParam(name = "categoryId", required = false) String categoryId,
                       @RequestParam(name = "tradeWanted", required = false) String tradeWanted,
                       @RequestParam(name = "quantity", required = false) String quantity,
                       @RequestParam(name = "quantityUnit", required = false) String quantityUnit,
                       @RequestParam(name = "fulfillmentMethodId", required = false) String fulfillmentMethodId,
                       @RequestParam(name = "availabilityNotes", required = false) String availabilityNotes,
                       @RequestParam(name = "pickupDropoffNotes", required = false) String pickupDropoffNotes,
                       @RequestParam(name = "photos", required = false) List<MultipartFile> photos,
                       HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        ListingService.Form f = new ListingService.Form(
                Options.text(title), Options.text(description), Options.text(categoryId),
                Options.oneOf(listingType, ListingService.TYPES), Options.oneOf(offeringKind, ListingService.KINDS),
                Options.text(tradeWanted), Options.text(quantity), Options.text(quantityUnit),
                Options.text(fulfillmentMethodId), Options.text(availabilityNotes), Options.text(pickupDropoffNotes));
        ListingService.Result result = listingService.update(user.userId(), id, f, photos);
        if (result.created()) {
            redirect.addFlashAttribute("notice", "Your changes are saved.");
            return "redirect:/community/listings/" + id;
        }
        var found = listings.ownedListing(id, user.userId());
        if (found.isEmpty()) {
            redirect.addFlashAttribute("problems", result.errors());
            return "redirect:/community/my/listings";
        }
        Map<String, String> form = new HashMap<>();
        form.put("offeringKind", nz(f.offeringKind()));
        form.put("listingType", nz(f.listingType()));
        form.put("title", nz(f.title()));
        form.put("description", nz(f.description()));
        form.put("categoryId", nz(f.categoryId()));
        form.put("tradeWanted", nz(f.tradeWanted()));
        form.put("quantity", nz(f.quantity()));
        form.put("quantityUnit", nz(f.quantityUnit()));
        form.put("fulfillmentMethodId", nz(f.fulfillmentMethodId()));
        form.put("availabilityNotes", nz(f.availabilityNotes()));
        form.put("pickupDropoffNotes", nz(f.pickupDropoffNotes()));
        return renderEdit(id, user, found.get(), form, result.errors(), model);
    }

    private String renderEdit(long id, SessionUser user, Map<String, Object> listing, Map<String, String> form,
                              List<String> errors, Model model) {
        model.addAttribute("pageTitle", "Edit Listing");
        model.addAttribute("active", "/community/my/listings");
        model.addAttribute("formAction", "/community/my/listings/" + id + "/edit");
        model.addAttribute("heading", "Edit listing");
        model.addAttribute("submitLabel", "Save changes");
        model.addAttribute("editing", true);
        model.addAttribute("currentPhotos", ListingStyle.allPhotos(listing.get("listing_images")));
        model.addAttribute("methods", listings.fulfillmentMethods());
        model.addAttribute("location", listings.profileLocation(user.userId()));
        model.addAttribute("form", form);
        model.addAttribute("errors", errors);
        model.addAttribute("maxPhotos", ListingPhotoStorage.MAX_PHOTOS);
        return "CommunityPostListing";
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }

    private static String text(Object o) {
        return o == null ? "" : o.toString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
