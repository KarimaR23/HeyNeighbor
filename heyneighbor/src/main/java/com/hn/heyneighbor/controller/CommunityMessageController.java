package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.MessageRepository;
import com.hn.heyneighbor.repository.NotificationRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.MessageService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Objects;

/** Messaging (All Roles) for Community Users: inbox, one conversation, reply, and contacting a listing owner. */
@Controller
public class CommunityMessageController {

    private final MessageRepository messages;
    private final MessageService service;
    private final NotificationRepository notifications;

    public CommunityMessageController(MessageRepository messages, MessageService service, NotificationRepository notifications) {
        this.messages = messages;
        this.service = service;
        this.notifications = notifications;
    }

    @GetMapping("/community/messages")
    public String inbox(HttpServletRequest request, Model model) {
        SessionUser user = user(request);
        model.addAttribute("pageTitle", "Messages");
        model.addAttribute("active", "/community/messages");
        model.addAttribute("threads", messages.inbox(user.userId()));
        model.addAttribute("open", null);
        model.addAttribute("items", List.of());
        model.addAttribute("draft", "");
        return "CommunityMessages";
    }

    @GetMapping("/community/messages/{id:\\d+}")
    public String conversation(@PathVariable long id, HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        var open = messages.conversation(id, user.userId());
        if (open.isEmpty()) {
            redirect.addFlashAttribute("problems", List.of("That conversation could not be found."));
            return "redirect:/community/messages";
        }
        messages.markRead(id, user.userId());
        notifications.markConversationRead(user.userId(), id);
        model.addAttribute("pageTitle", "Messages");
        model.addAttribute("active", "/community/messages");
        model.addAttribute("threads", messages.inbox(user.userId()));
        model.addAttribute("open", open.get());
        model.addAttribute("items", messages.messages(id));
        if (!model.containsAttribute("draft")) model.addAttribute("draft", "");
        // the counter in the top bar was worked out before this conversation was marked read
        model.addAttribute("unreadMessages", messages.unreadTotal(user.userId()));
        model.addAttribute("unreadNotifications", notifications.unreadCount(user.userId()));
        return "CommunityMessages";
    }

    @PostMapping("/community/messages/{id:\\d+}")
    public String send(@PathVariable long id, @RequestParam(name = "text", required = false) String text,
                       HttpServletRequest request, RedirectAttributes redirect) {
        var sent = service.send(id, user(request).userId(), Options.text(text));
        if (!sent.ok()) {
            redirect.addFlashAttribute("problems", List.of(sent.error()));
            redirect.addFlashAttribute("draft", text == null ? "" : text);
        }
        return "redirect:/community/messages/" + id + "#latest";
    }

    /** Request Item or Service: "contact the listing owner" from the listing page. */
    @PostMapping("/community/messages/start/{listingId:\\d+}")
    public String start(@PathVariable long listingId, HttpServletRequest request, RedirectAttributes redirect) {
        var sent = service.contactOwner(listingId, user(request).userId());
        if (!sent.ok()) {
            redirect.addFlashAttribute("problems", List.of(sent.error()));
            return "redirect:/community/listings/" + listingId;
        }
        return "redirect:/community/messages/" + sent.conversationId() + "#latest";
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }
}
