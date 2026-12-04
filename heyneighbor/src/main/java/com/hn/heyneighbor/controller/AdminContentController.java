package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.ContentAdminRepository;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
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
 * Administrator: Manage Platform Content. All paths need content. Manage (AccessRules).
 *   GET  /admin/content?type=listings|profiles|reviews&amp;q=&amp;status=
 *   POST /admin/content/{type}/{id}/action     hide, remove, restore or clear_bio, with a reason
 * Nothing is deleted: listings and reviews change status, and a profile bio is cleared.
 */
@Controller
public class AdminContentController {

    static final List<String> TYPES = List.of("listings", "profiles", "reviews");
    static final int REASON_MAX = 500;

    private final ContentAdminRepository content;
    private final TransactionTemplate transaction;

    public AdminContentController(ContentAdminRepository content, TransactionTemplate transaction) {
        this.content = content;
        this.transaction = transaction;
    }

    @GetMapping("/admin/content")
    public String page(@RequestParam(name = "type", required = false) String type,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       Model model) {
        String kind = Options.oneOf(type, TYPES);
        if (kind == null) {
            kind = "listings";
        }
        String query = Options.text(q);
        List<String> statuses = statusesFor(kind);
        String statusFilter = Options.oneOf(status, statuses);

        List<Map<String, Object>> rows = switch (kind) {
            case "profiles" -> content.searchProfiles(query, statusFilter);
            case "reviews" -> content.searchReviews(query, statusFilter);
            default -> content.searchListings(query, statusFilter);
        };

        model.addAttribute("pageTitle", "Platform Content");
        model.addAttribute("type", kind);
        model.addAttribute("types", TYPES);
        model.addAttribute("rows", rows);
        model.addAttribute("statuses", statuses);
        model.addAttribute("q", query == null ? "" : query);
        model.addAttribute("status", statusFilter);
        return "AdminContent";
    }

    @PostMapping("/admin/content/{type}/{id}/action")
    public String act(@PathVariable String type, @PathVariable long id,
                      @RequestParam(name = "action", required = false) String action,
                      @RequestParam(name = "reason", required = false) String reason,
                      RedirectAttributes redirect) {
        String back = "redirect:/admin/content?type=" + (TYPES.contains(type) ? type : "listings");
        if (!TYPES.contains(type)) {
            redirect.addFlashAttribute("error", "That kind of content does not exist.");
            return back;
        }
        String cleanAction = Options.text(action);
        String cleanReason = Options.text(reason);
        String problem = checkReason(cleanAction, cleanReason);
        if (problem != null) {
            redirect.addFlashAttribute("error", problem);
            return back;
        }
        Optional<Map<String, Object>> found = content.find(type, id);
        if (found.isEmpty()) {
            redirect.addFlashAttribute("error", "That item no longer exists.");
            return back;
        }
        Map<String, Object> item = found.get();
        String current = (String) item.get("status");
        long ownerId = ((Number) item.get("owner_id")).longValue();
        String label = String.valueOf(item.get("label"));

        String message;
        if ("profiles".equals(type)) {
            if (!"clear_bio".equals(cleanAction)) {
                redirect.addFlashAttribute("error", "The only action for a profile is clearing its bio.");
                return back;
            }
            String done = transaction.execute(status -> {
                if (content.clearBio(id) == 0) {
                    return null;
                }
                content.notifyUser(ownerId, "Your profile was edited by an administrator",
                        "The bio on your profile was cleared. Reason: " + cleanReason);
                return "Bio cleared for " + label + ".";
            });
            if (done == null) {
                redirect.addFlashAttribute("error", "That profile has no bio to clear.");
                return back;
            }
            message = done;
        } else {
            String next = nextStatus(type, cleanAction, current);
            if (next == null) {
                redirect.addFlashAttribute("error", "You cannot " + cleanAction + " something that is " + current + ".");
                return back;
            }
            String done = transaction.execute(status -> {
                if (content.setStatus(type, id, current, next) == 0) {
                    return null;
                }
                content.notifyUser(ownerId, "An administrator reviewed your " + singular(type),
                        "Your " + singular(type) + " (" + label + ") is now " + next + ". Reason: " + cleanReason);
                return singular(type).substring(0, 1).toUpperCase() + singular(type).substring(1)
                        + " \"" + label + "\" is now " + next + ".";
            });
            if (done == null) {
                redirect.addFlashAttribute("error", "Someone else changed this item first. Search again and retry.");
                return back;
            }
            message = done;
        }
        redirect.addFlashAttribute("message", message);
        return back;
    }

    /** Statuses a kind of content can be filtered by. */
    static List<String> statusesFor(String type) {
        return switch (type) {
            case "profiles" -> Options.ACCOUNT_STATUSES;
            case "reviews" -> List.of("visible", "hidden", "removed");
            default -> List.of("active", "reserved", "completed", "inactive", "hidden", "removed", "expired");
        };
    }

    /** The status the action leads to, or null when the action does not apply to the current status. */
    static String nextStatus(String type, String action, String current) {
        if (action == null) {
            return null;
        }
        boolean listing = "listings".equals(type);
        return switch (action) {
            case "hide" ->
                    !"hidden".equals(current) && !"removed".equals(current) && (!listing || !"completed".equals(current))
                            ? "hidden" : null;
            case "remove" -> !"removed".equals(current) ? "removed" : null;
            case "restore" -> {
                if ("hidden".equals(current) || "removed".equals(current)) {
                    yield listing ? "active" : "visible";
                }
                yield null;
            }
            default -> null;
        };
    }

    /** A reason is always required, so the person who owns the item can be told why. */
    static String checkReason(String action, String reason) {
        if (action == null || !List.of("hide", "remove", "restore", "clear_bio").contains(action)) {
            return "Choose one of the listed actions.";
        }
        if (reason == null) {
            return "Enter a reason. The owner will be notified.";
        }
        if (reason.length() > REASON_MAX) {
            return "The reason must be " + REASON_MAX + " characters or fewer.";
        }
        return null;
    }

    private static String singular(String type) {
        return switch (type) {
            case "listings" -> "listing";
            case "reviews" -> "review";
            default -> "profile";
        };
    }
}