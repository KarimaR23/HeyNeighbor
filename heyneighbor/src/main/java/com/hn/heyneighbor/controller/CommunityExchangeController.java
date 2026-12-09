package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.ExchangeRepository;
import com.hn.heyneighbor.repository.ProfileRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import com.hn.heyneighbor.service.ExchangeService;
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
import java.util.Objects;

/**
 * Community User requirements on one page, "Requests & Exchanges":
 *   Request Item or Service, Propose and Manage Trade, Complete Exchange (/community/exchanges, exchange.participate)
 *   Rate and Review Exchange (/community/reviews, review.create)
 */
@Controller
public class CommunityExchangeController {

    private final ExchangeService service;
    private final ExchangeRepository exchanges;
    private final ProfileRepository profiles;

    public CommunityExchangeController(ExchangeService service, ExchangeRepository exchanges, ProfileRepository profiles) {
        this.service = service;
        this.exchanges = exchanges;
        this.profiles = profiles;
    }

    @GetMapping("/community/exchanges")
    public String page(@RequestParam(name = "tab", required = false) String tab, HttpServletRequest request, Model model) {
        SessionUser user = user(request);
        List<Map<String, Object>> received = exchanges.incomingRequests(user.userId());
        List<Map<String, Object>> sent = exchanges.outgoingRequests(user.userId());
        List<Map<String, Object>> deals = exchanges.exchangesFor(user.userId());
        String shown = tab != null && List.of("received", "sent", "exchanges").contains(tab) ? tab
                : (received.stream().anyMatch(r -> "pending".equals(r.get("request_status"))) ? "received" : "exchanges");

        model.addAttribute("pageTitle", "Requests & Exchanges");
        model.addAttribute("active", "/community/exchanges");
        model.addAttribute("tab", shown);
        model.addAttribute("received", received);
        model.addAttribute("sent", sent);
        model.addAttribute("deals", deals);
        model.addAttribute("pendingReceived", received.stream().filter(r -> "pending".equals(r.get("request_status"))).count());
        model.addAttribute("pendingSent", sent.stream().filter(r -> "pending".equals(r.get("request_status"))).count());
        model.addAttribute("reservedCount", deals.stream().filter(d -> "reserved".equals(d.get("exchange_status"))).count());
        return "CommunityExchanges";
    }

    // ---------------------------------------------------------------- from the listing page

    @PostMapping("/community/exchanges/request/{listingId:\\d+}")
    public String request(@PathVariable long listingId,
                          @RequestParam(name = "message", required = false) String message,
                          @RequestParam(name = "quantity", required = false) String quantity,
                          HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.request(listingId, user(request).userId(), Options.text(message), Options.text(quantity));
        if (!out.ok()) {
            redirect.addFlashAttribute("problems", out.errors());
            return "redirect:/community/listings/" + listingId;
        }
        redirect.addFlashAttribute("notice", "Request sent! The owner has been notified. You can keep talking here.");
        return "redirect:/community/messages/" + out.conversationId();
    }

    @PostMapping("/community/exchanges/trade/{listingId:\\d+}")
    public String proposeTrade(@PathVariable long listingId,
                               @RequestParam(name = "offeredListingId", required = false) String offeredListingId,
                               @RequestParam(name = "offeredDescription", required = false) String offeredDescription,
                               @RequestParam(name = "message", required = false) String message,
                               HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.proposeTrade(listingId, user(request).userId(), Options.text(offeredListingId),
                Options.text(offeredDescription), Options.text(message));
        if (!out.ok()) {
            redirect.addFlashAttribute("problems", out.errors());
            return "redirect:/community/listings/" + listingId;
        }
        redirect.addFlashAttribute("notice", "Trade proposed! The owner can accept or decline it.");
        return "redirect:/community/messages/" + out.conversationId();
    }

    // ---------------------------------------------------------------- managing requests

    @PostMapping("/community/exchanges/requests/{id:\\d+}/approve")
    public String approve(@PathVariable long id, HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.approve(id, user(request).userId());
        return done(out, "Accepted. The listing is reserved. Arrange the handoff in Messages.", "exchanges", "received", redirect);
    }

    @PostMapping("/community/exchanges/requests/{id:\\d+}/decline")
    public String decline(@PathVariable long id, @RequestParam(name = "reason", required = false) String reason,
                          HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.decline(id, user(request).userId(), Options.text(reason));
        return done(out, "Request declined. They have been notified.", "received", "received", redirect);
    }

    @PostMapping("/community/exchanges/requests/{id:\\d+}/withdraw")
    public String withdraw(@PathVariable long id, HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.withdraw(id, user(request).userId());
        return done(out, "Request withdrawn.", "sent", "sent", redirect);
    }

    // ---------------------------------------------------------------- Complete Exchange

    @PostMapping("/community/exchanges/{id:\\d+}/complete")
    public String complete(@PathVariable long id, HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.complete(id, user(request).userId());
        return done(out, "Exchange completed. Leave a review to help the community.", "exchanges", "exchanges", redirect);
    }

    @PostMapping("/community/exchanges/{id:\\d+}/cancel")
    public String cancel(@PathVariable long id, @RequestParam(name = "reason", required = false) String reason,
                         HttpServletRequest request, RedirectAttributes redirect) {
        var out = service.cancel(id, user(request).userId(), Options.text(reason));
        return done(out, "Exchange cancelled. The listing is back in the community feed.", "exchanges", "exchanges", redirect);
    }

    // ---------------------------------------------------------------- Rate and Review Exchange

    /** Exchanges waiting for a review, and what people said about me. */
    @GetMapping("/community/reviews")
    public String reviews(HttpServletRequest request, Model model) {
        SessionUser user = user(request);
        model.addAttribute("pageTitle", "Reviews");
        model.addAttribute("active", "/community/reviews");
        model.addAttribute("toReview", exchanges.exchangesFor(user.userId()).stream()
                .filter(d -> "completed".equals(d.get("exchange_status")) && !Boolean.TRUE.equals(d.get("reviewed"))).toList());
        model.addAttribute("aboutMe", profiles.reviewsAbout(user.userId()));
        model.addAttribute("me", profiles.publicProfile(user.userId()).orElse(Map.of()));
        return "CommunityReviews";
    }

    @GetMapping("/community/reviews/new/{exchangeId:\\d+}")
    public String reviewForm(@PathVariable long exchangeId, HttpServletRequest request, Model model, RedirectAttributes redirect) {
        var x = exchanges.reviewableExchange(exchangeId, user(request).userId());
        if (x.isEmpty() || Boolean.TRUE.equals(x.get().get("reviewed"))) {
            redirect.addFlashAttribute("problems", List.of(x.isEmpty()
                    ? "You can only review a completed exchange you took part in." : "You already reviewed this exchange."));
            return "redirect:/community/reviews";
        }
        return renderReview(x.get(), Map.of("overall", "", "reliability", "", "friendliness", "", "comment", ""), null, model);
    }

    @PostMapping("/community/reviews/new/{exchangeId:\\d+}")
    public String review(@PathVariable long exchangeId,
                         @RequestParam(name = "overall", required = false) String overall,
                         @RequestParam(name = "reliability", required = false) String reliability,
                         @RequestParam(name = "friendliness", required = false) String friendliness,
                         @RequestParam(name = "comment", required = false) String comment,
                         HttpServletRequest request, Model model, RedirectAttributes redirect) {
        SessionUser user = user(request);
        var out = service.review(exchangeId, user.userId(), Options.text(overall), Options.text(reliability),
                Options.text(friendliness), Options.text(comment));
        if (out.ok()) {
            redirect.addFlashAttribute("notice", "Thanks! Your review is posted on their profile.");
            return "redirect:/community/reviews";
        }
        var x = exchanges.reviewableExchange(exchangeId, user.userId());
        if (x.isEmpty()) {
            redirect.addFlashAttribute("problems", out.errors());
            return "redirect:/community/reviews";
        }
        return renderReview(x.get(), Map.of("overall", nz(overall), "reliability", nz(reliability),
                "friendliness", nz(friendliness), "comment", nz(comment)), out.errors(), model);
    }

    private String renderReview(Map<String, Object> exchange, Map<String, String> form, List<String> errors, Model model) {
        model.addAttribute("pageTitle", "Review Exchange");
        model.addAttribute("active", "/community/reviews");
        model.addAttribute("x", exchange);
        model.addAttribute("questions", List.of("overall", "reliability", "friendliness"));
        model.addAttribute("form", form);
        model.addAttribute("errors", errors);
        return "CommunityReviewForm";
    }

    private static String done(ExchangeService.Outcome out, String success, String okTab, String failTab, RedirectAttributes redirect) {
        if (out.ok()) {
            redirect.addFlashAttribute("notice", success);
            return "redirect:/community/exchanges?tab=" + okTab;
        }
        redirect.addFlashAttribute("problems", out.errors());
        return "redirect:/community/exchanges?tab=" + failTab;
    }

    private static SessionUser user(HttpServletRequest request) {
        return Objects.requireNonNull(CurrentUser.get(request));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
