package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.NotificationRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;
import java.util.Objects;

/** View Notifications (All Roles) for Community Users. /community/notifications needs notification.view. */
@Controller
public class CommunityNotificationController {

    private final NotificationRepository notifications;

    public CommunityNotificationController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/community/notifications")
    public String list(HttpServletRequest request, Model model) {
        model.addAttribute("pageTitle", "Notifications");
        model.addAttribute("active", "/community/notifications");
        model.addAttribute("items", notifications.forUser(user(request).userId()));
        return "CommunityNotifications";
    }

    /** Marks the alert read and goes to what it is about. */
    @GetMapping("/community/notifications/{id:\\d+}")
    public String open(@PathVariable long id, HttpServletRequest request) {
        var n = notifications.open(id, user(request).userId());
        return n.map(CommunityNotificationController::target).orElse("redirect:/community/notifications");
    }

    @PostMapping("/community/notifications/read-all")
    public String readAll(HttpServletRequest request, RedirectAttributes redirect) {
        notifications.markAllRead(user(request).userId());
        redirect.addFlashAttribute("notice", "All notifications marked read.");
        return "redirect:/community/notifications";
    }

    private static String target(Map<String, Object> n) {
        String entity = n.get("related_entity_type") == null ? "" : n.get("related_entity_type").toString();
        Object id = n.get("related_entity_id");
        String type = String.valueOf(n.get("notification_type"));
        return switch (entity) {
            case "conversation" -> "redirect:/community/messages/" + id + "#latest";
            case "listing" -> "redirect:/community/listings/" + id;
            case "review" -> "redirect:/community/reviews";
            case "request" -> "redirect:/community/exchanges?tab="
                    + ("request_received".equals(type) || "trade_proposed".equals(type) ? "received" : "sent");
            case "exchange" -> "redirect:/community/exchanges?tab=exchanges";
            case "report" -> "redirect:/community/reports";
            default -> "redirect:/community/notifications";
        };
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }
}
