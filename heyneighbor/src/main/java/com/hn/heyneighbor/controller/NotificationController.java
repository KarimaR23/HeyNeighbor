package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.NotificationRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class NotificationController {

    private final NotificationRepository notifications;

    public NotificationController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/support/notifications")
    public String notifications(
            HttpServletRequest request,
            Model model) {

        SessionUser user = CurrentUser.get(request);

        model.addAttribute(
                "pageTitle",
                "🔔 Notifications"
        );

        model.addAttribute(
                "unreadCount",
                notifications.unreadCount(user.userId())
        );

        model.addAttribute(
                "rows",
                notifications.forUser(user.userId())
        );

        return "Notifications";
    }
}