package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.CommunityListingRepository;
import com.hn.heyneighbor.repository.ProfileRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.ProfileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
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
 * Profile Management (All Roles) for Community Users, and public user profiles
 * (/community/users/{id} under listing.browse; /community/profile needs profile.edit_own).
 */
@Controller
public class CommunityProfileController {

    private final ProfileRepository profiles;
    private final ProfileService service;
    private final CommunityListingRepository listings;

    public CommunityProfileController(ProfileRepository profiles, ProfileService service, CommunityListingRepository listings) {
        this.profiles = profiles;
        this.service = service;
        this.listings = listings;
    }

    /** Public profile: avatar, rating, bio, what they offer, active listings and reviews. */
    @GetMapping("/community/users/{id:\\d+}")
    public String publicProfile(@PathVariable long id, HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        var p = profiles.publicProfile(id);
        if (p.isEmpty()) {
            redirect.addFlashAttribute("problems", List.of("That profile is not available."));
            return "redirect:/community/listings";
        }
        model.addAttribute("pageTitle", (String) p.get().get("display_name"));
        model.addAttribute("active", id == user.userId() ? "/community/profile" : "/community/listings");
        model.addAttribute("p", p.get());
        model.addAttribute("mine", id == user.userId());
        model.addAttribute("offering", profiles.offeringCategories(id));
        model.addAttribute("listingsOf", ListingStyle.decorate(listings.activeListingsOf(id, user.userId(), -1, 12)));
        model.addAttribute("reviews", profiles.reviewsAbout(id));
        return "CommunityProfile";
    }

    @GetMapping("/community/profile")
    public String myProfile(HttpServletRequest request) {
        return "redirect:/community/users/" + user(request).userId();
    }

    @GetMapping("/community/profile/edit")
    public String edit(HttpServletRequest request, Model model) {
        Map<String, Object> own = profiles.own(user(request).userId());
        Map<String, String> form = new HashMap<>();
        for (String key : List.of("display_name", "phone", "bio", "city", "state", "postal_code",
                "default_search_radius_miles", "latitude", "longitude")) {
            form.put(key, own.get(key) == null ? "" : own.get(key).toString());
        }
        return render(own, form, null, model);
    }

    @PostMapping("/community/profile/edit")
    public String save(@RequestParam(name = "displayName", required = false) String displayName,
                       @RequestParam(name = "phone", required = false) String phone,
                       @RequestParam(name = "bio", required = false) String bio,
                       @RequestParam(name = "city", required = false) String city,
                       @RequestParam(name = "state", required = false) String state,
                       @RequestParam(name = "postalCode", required = false) String postalCode,
                       @RequestParam(name = "radius", required = false) String radius,
                       @RequestParam(name = "latitude", required = false) String latitude,
                       @RequestParam(name = "longitude", required = false) String longitude,
                       @RequestParam(name = "avatar", required = false) MultipartFile avatar,
                       HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        ProfileService.Form f = new ProfileService.Form(Options.text(displayName), Options.text(phone), Options.text(bio),
                Options.text(city), Options.text(state), Options.text(postalCode), Options.text(radius),
                Options.text(latitude), Options.text(longitude));
        List<String> errors = service.update(user.userId(), f, avatar);
        if (errors.isEmpty()) {
            // keep the name in the top bar in step with the new display name
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.setAttribute(CurrentUser.SESSION_KEY,
                        new SessionUser(user.userId(), f.displayName(), user.email(), user.roleName()));
            }
            redirect.addFlashAttribute("notice", "Your profile is updated.");
            return "redirect:/community/users/" + user.userId();
        }
        Map<String, String> form = new HashMap<>();
        form.put("display_name", nz(displayName));
        form.put("phone", nz(phone));
        form.put("bio", nz(bio));
        form.put("city", nz(city));
        form.put("state", nz(state));
        form.put("postal_code", nz(postalCode));
        form.put("default_search_radius_miles", nz(radius));
        form.put("latitude", nz(latitude));
        form.put("longitude", nz(longitude));
        return render(profiles.own(user.userId()), form, errors, model);
    }

    private String render(Map<String, Object> own, Map<String, String> form, List<String> errors, Model model) {
        model.addAttribute("pageTitle", "Edit Profile");
        model.addAttribute("active", "/community/profile");
        model.addAttribute("own", own);
        model.addAttribute("form", form);
        model.addAttribute("errors", errors);
        return "CommunityProfileEdit";
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
