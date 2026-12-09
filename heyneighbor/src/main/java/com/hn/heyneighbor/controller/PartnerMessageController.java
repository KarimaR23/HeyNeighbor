package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.PartnerMessageRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PartnerMessageController {

    private final PartnerMessageRepository messaging;

    public PartnerMessageController(PartnerMessageRepository messaging) {
        this.messaging = messaging;
    }

    /** Display conversations and message history. */
    @GetMapping("/partner/messages")
    public String viewMessages(
            @RequestParam(required = false) Long conversationId,
            HttpServletRequest request,
            Model model) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        model.addAttribute("pageTitle", "Messages");
        model.addAttribute("active", "messages");
        model.addAttribute("currentUserId", user.userId());

        model.addAttribute("availableRequests",
                messaging.availableRequests(user.userId()));

        model.addAttribute("conversations",
                messaging.conversations(user.userId()));

        // Load the selected conversation.
        if (conversationId != null) {

            var conversation = messaging.findConversation(
                    conversationId, user.userId());

            if (conversation == null) {
                return "error/403";
            }

            model.addAttribute("selectedConversation", conversation);

            model.addAttribute("messages",
                    messaging.messages(conversationId, user.userId()));
        }

        return "PartnerMessages";
    }

    /** Start or open a conversation about a resource request. */
    @PostMapping("/partner/messages/open")
    public String openConversation(
            @RequestParam long requestId,
            HttpServletRequest request,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        try {

            long conversationId = messaging.openConversation(
                    requestId, user.userId());

            redirect.addAttribute("conversationId", conversationId);

        } catch (IllegalStateException e) {

            redirect.addFlashAttribute("error", e.getMessage());
        }

        return "redirect:/partner/messages";
    }

    /** Send a message to the other conversation participant. */
    @PostMapping("/partner/messages/send")
    public String sendMessage(
            @RequestParam long conversationId,
            @RequestParam String message,
            HttpServletRequest request,
            RedirectAttributes redirect) {

        SessionUser user = CurrentUser.get(request);

        if (user == null || !"community_partner".equals(user.roleName())) {
            return "error/403";
        }

        if (messaging.findConversation(
                conversationId, user.userId()) == null) {

            return "error/403";
        }

        try {

            messaging.sendMessage(
                    conversationId, user.userId(), message);

        } catch (IllegalStateException e) {

            redirect.addFlashAttribute("error", e.getMessage());
        }

        redirect.addAttribute("conversationId", conversationId);

        return "redirect:/partner/messages";
    }
}