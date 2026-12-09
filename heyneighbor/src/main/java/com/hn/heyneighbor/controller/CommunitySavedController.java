package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.CommunityListingRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Objects;

/** Community User: Manage Favorites and Recently Viewed Listings (under listing.browse). */
@Controller
public class CommunitySavedController {

    private final CommunityListingRepository listings;

    public CommunitySavedController(CommunityListingRepository listings) {
        this.listings = listings;
    }

    @GetMapping("/community/favorites")
    public String favorites(HttpServletRequest request, Model model) {
        SessionUser user = user(request);
        model.addAttribute("pageTitle", "Favorites");
        model.addAttribute("active", "/community/favorites");
        model.addAttribute("mode", "favorites");
        model.addAttribute("rows", ListingStyle.decorate(listings.favorites(user.userId())));
        return "CommunitySaved";
    }

    @GetMapping("/community/recent")
    public String recent(HttpServletRequest request, Model model) {
        SessionUser user = user(request);
        model.addAttribute("pageTitle", "Recently Viewed");
        model.addAttribute("active", "/community/recent");
        model.addAttribute("mode", "recent");
        model.addAttribute("rows", ListingStyle.decorate(listings.recentlyViewedAll(user.userId())));
        return "CommunitySaved";
    }

    /** Save or un-save a listing; comes back to the listing, or to Favorites when un-saved from there. */
    @PostMapping("/community/favorites/{listingId:\\d+}")
    public String toggle(@PathVariable long listingId, @RequestParam(name = "from", required = false) String from,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser user = user(request);
        if (listings.detail(listingId, user.userId()).isEmpty()) {
            redirect.addFlashAttribute("problems", java.util.List.of("That listing is not available."));
            return "redirect:/community/favorites";
        }
        boolean saved = listings.toggleFavorite(user.userId(), listingId);
        redirect.addFlashAttribute("notice", saved ? "Saved to your favorites." : "Removed from your favorites.");
        return "favorites".equals(from) ? "redirect:/community/favorites" : "redirect:/community/listings/" + listingId;
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }
}
