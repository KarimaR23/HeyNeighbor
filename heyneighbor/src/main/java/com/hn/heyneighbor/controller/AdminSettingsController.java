package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.SettingsAdminRepository;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Administrator: Manage System Configuration. All paths need setting. Update (AccessRules).
 *   GET  /admin/settings, fulfillment methods, listing statuses
 *   POST /admin/settings/value                        change one setting
 *   POST /admin/settings/methods                      add a fulfillment method
 *   POST /admin/settings/methods/{id}/{state}         activate or deactivate a method
 */
@Controller
public class AdminSettingsController {

    static final List<String> LISTING_STATUSES =
            List.of("active", "reserved", "completed", "inactive", "hidden", "removed", "expired");
    /** What a newly posted listing may start as. */
    static final List<String> START_STATUSES = List.of("active", "inactive", "hidden");

    private final SettingsAdminRepository settings;

    public AdminSettingsController(SettingsAdminRepository settings) {
        this.settings = settings;
    }

    @GetMapping("/admin/settings")
    public String page(Model model) {
        model.addAttribute("pageTitle", "System Settings");
        model.addAttribute("settings", settings.settings());
        model.addAttribute("methods", settings.fulfillmentMethods());
        model.addAttribute("listingStatuses", LISTING_STATUSES);
        return "AdminSettings";
    }

    @PostMapping("/admin/settings/value")
    public String change(@RequestParam(name = "key", required = false) String key,
                         @RequestParam(name = "value", required = false) String value,
                         HttpServletRequest request, RedirectAttributes redirect) {
        SessionUser me = CurrentUser.get(request);
        if (me == null) {
            return "redirect:/login";
        }
        Optional<Map<String, Object>> found = key == null ? Optional.empty() : settings.findSetting(key);
        if (found.isEmpty()) {
            redirect.addFlashAttribute("error", "That setting does not exist.");
            return "redirect:/admin/settings";
        }
        String type = (String) found.get().get("value_type");
        String oldValue = (String) found.get().get("setting_value");
        String newValue = Options.text(value);

        String problem = validate(key, type, newValue);
        if (problem == null) {
            problem = crossCheck(key, newValue, settings.value("search.max_radius_miles"),
                    settings.value("search.default_radius_miles"));
        }
        if (problem != null) {
            redirect.addFlashAttribute("error", problem);
            return "redirect:/admin/settings";
        }
        if (settings.updateSetting(key, oldValue, newValue, me.userId()) == 0) {
            redirect.addFlashAttribute("error", "Someone else changed this setting first. Check its value and try again.");
        } else {
            redirect.addFlashAttribute("message", key + " changed from " + oldValue + " to " + newValue + ".");
        }
        return "redirect:/admin/settings";
    }

    @PostMapping("/admin/settings/methods")
    public String addMethod(@RequestParam(name = "name", required = false) String name,
                            @RequestParam(name = "description", required = false) String description,
                            RedirectAttributes redirect) {
        String clean = Options.text(name);
        if (clean == null || clean.length() > 40) {
            redirect.addFlashAttribute("error", "Enter a method name of 40 characters or fewer.");
        } else if (settings.methodNameTaken(clean)) {
            redirect.addFlashAttribute("error", "A fulfillment method with that name already exists.");
        } else {
            settings.addMethod(clean, Options.text(description));
            redirect.addFlashAttribute("message", "Fulfillment method \"" + clean + "\" was added.");
        }
        return "redirect:/admin/settings";
    }

    @PostMapping("/admin/settings/methods/{id}/{state}")
    public String toggleMethod(@PathVariable long id, @PathVariable String state, RedirectAttributes redirect) {
        boolean activate = "activate".equals(state);
        if (!activate && !"deactivate".equals(state)) {
            redirect.addFlashAttribute("error", "Choose activate or deactivate.");
        } else if (!activate && settings.activeMethodCount() <= 1) {
            redirect.addFlashAttribute("error", "At least one fulfillment method must stay active.");
        } else if (settings.setMethodActive(id, activate) == 0) {
            redirect.addFlashAttribute("error", "That method does not exist or is already " + (activate ? "active." : "inactive."));
        } else {
            redirect.addFlashAttribute("message", "Fulfillment method " + (activate ? "activated." : "deactivated."));
        }
        return "redirect:/admin/settings";
    }

    // ------------------------------------------------------------------ rules

    /** Checks one value against its type and the limits that make sense for that key. Null means acceptable. */
    static String validate(String key, String type, String value) {
        if (value == null) {
            return "Enter a value.";
        }
        if (value.length() > 500) {
            return "The value must be 500 characters or fewer.";
        }
        switch (type) {
            case "integer" -> {
                int n;
                try {
                    n = Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    return "Enter a whole number.";
                }
                int[] range = rangeFor(key);
                if (n < range[0] || n > range[1]) {
                    return key + " must be between " + range[0] + " and " + range[1] + ".";
                }
            }
            case "boolean" -> {
                if (!"true".equals(value) && !"false".equals(value)) {
                    return "Choose true or false.";
                }
            }
            case "decimal" -> {
                try {
                    Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    return "Enter a number.";
                }
            }
            default -> {
                if ("listing.default_status".equals(key) && !START_STATUSES.contains(value)) {
                    return "A new listing can start as: " + String.join(", ", START_STATUSES) + ".";
                }
            }
        }
        return null;
    }

    static int[] rangeFor(String key) {
        return switch (key) {
            case "search.max_radius_miles", "search.default_radius_miles" -> new int[]{1, 500};
            case "listing.max_photos" -> new int[]{0, 20};
            case "listing.default_expiry_days", "moderation.max_restriction_days" -> new int[]{1, 365};
            case "account.min_password_length" -> new int[]{6, 64};
            default -> new int[]{0, 1_000_000};
        };
    }

    /** The default search radius can never be larger than the maximum. Null means acceptable. */
    static String crossCheck(String key, String newValue, String currentMax, String currentDefault) {
        try {
            if ("search.max_radius_miles".equals(key) && currentDefault != null
                    && Integer.parseInt(newValue) < Integer.parseInt(currentDefault)) {
                return "The maximum radius cannot be smaller than the default radius (" + currentDefault + ").";
            }
            if ("search.default_radius_miles".equals(key) && currentMax != null
                    && Integer.parseInt(newValue) > Integer.parseInt(currentMax)) {
                return "The default radius cannot be larger than the maximum radius (" + currentMax + ").";
            }
        } catch (NumberFormatException e) {
            return null;   // validate() already refused anything that is not a number
        }
        return null;
    }
}
