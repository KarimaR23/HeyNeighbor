package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.CommunityListingRepository;
import com.hn.heyneighbor.repository.ExchangeRepository;
import com.hn.heyneighbor.repository.MessageRepository;
import com.hn.heyneighbor.repository.NotificationRepository;
import com.hn.heyneighbor.repository.ProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Community User requirements:
 *   Request Item or Service    - request(...)
 *   Propose and Manage Trade   - proposeTrade(...), approve(...), decline(...), withdraw(...)
 *   Complete Exchange          - complete(...), cancel(...)
 *   Rate and Review Exchange   - review(...)
 * Every step also writes a short line into the request's conversation and notifies the other person.
 */
@Service
public class ExchangeService {

    static final int MESSAGE_MAX = 1000;
    static final int OFFER_MAX = 500;
    static final int REASON_MAX = 500;
    static final int COMMENT_MAX = 1000;

    /** What happened: the id it is about (request, exchange or review), a conversation to open, and any problems. */
    public record Outcome(long id, Long conversationId, List<String> errors) {
        public boolean ok() { return errors.isEmpty(); }
        static Outcome fail(String message) { return new Outcome(0, null, List.of(message)); }
        static Outcome fail(List<String> messages) { return new Outcome(0, null, List.copyOf(messages)); }
    }

    private final ExchangeRepository exchanges;
    private final CommunityListingRepository listings;
    private final MessageRepository messages;
    private final NotificationRepository notifications;
    private final ProfileRepository profiles;

    public ExchangeService(ExchangeRepository exchanges, CommunityListingRepository listings, MessageRepository messages,
                           NotificationRepository notifications, ProfileRepository profiles) {
        this.exchanges = exchanges;
        this.listings = listings;
        this.messages = messages;
        this.notifications = notifications;
        this.profiles = profiles;
    }

    // ---------------------------------------------------------------- Request Item or Service

    /** Express interest in a free item or service and send the owner a first message. */
    @Transactional
    public Outcome request(long listingId, long userId, String message, String quantityText) {
        List<String> errors = new ArrayList<>();
        Optional<Map<String, Object>> found = checkListingOpenTo(listingId, userId, errors);
        if (found.isEmpty()) return Outcome.fail(errors);
        Map<String, Object> listing = found.get();
        if ("trade".equals(listing.get("listing_type"))) {
            return Outcome.fail("This is a trade listing. Propose a trade instead.");
        }

        Integer quantity = null;
        if (quantityText != null) {
            quantity = whole(quantityText);
            Integer available = asInt(listing.get("quantity_available"));
            if (quantity == null || quantity < 1) {
                errors.add("Quantity must be a whole number of 1 or more, or left blank.");
            } else if (available != null && quantity > available) {
                errors.add("Only " + available + " left. Ask for " + available + " or fewer.");
            }
        }
        if (message != null && message.length() > MESSAGE_MAX) {
            errors.add("Your message must be " + MESSAGE_MAX + " characters or fewer.");
        }
        if (!errors.isEmpty()) return Outcome.fail(errors);

        long ownerId = asLong(listing.get("owner_user_id"));
        long requestId = exchanges.createRequest(listingId, userId, message, quantity, null, null);
        long conversationId = messages.create("request", listingId, requestId, userId, ownerId);
        messages.append(conversationId, userId, message != null ? message
                : "Hi! I'm interested in \"" + listing.get("title") + "\". Is it still available?");
        notifications.create(ownerId, "request_received", "New request for " + listing.get("title"),
                profiles.displayName(userId) + " asked for your listing.", "request", requestId);
        return new Outcome(requestId, conversationId, List.of());
    }

    // ---------------------------------------------------------------- Propose and Manage Trade

    /** Offer one of my own listings and/or describe what I can give, in exchange for a trade listing. */
    @Transactional
    public Outcome proposeTrade(long listingId, long userId, String offeredListingText, String offeredDescription, String message) {
        List<String> errors = new ArrayList<>();
        Optional<Map<String, Object>> found = checkListingOpenTo(listingId, userId, errors);
        if (found.isEmpty()) return Outcome.fail(errors);
        Map<String, Object> listing = found.get();
        if (!"trade".equals(listing.get("listing_type"))) {
            return Outcome.fail("This listing is free. Send a request instead of a trade.");
        }

        Long offeredListingId = null;
        if (offeredListingText != null) {
            Integer chosen = whole(offeredListingText);
            boolean mine = chosen != null && listings.tradeableListings(userId, listingId).stream()
                    .anyMatch(l -> chosen.equals(asInt(l.get("listing_id"))));
            if (!mine) {
                errors.add("Choose one of your own active listings to offer.");
            } else {
                offeredListingId = chosen.longValue();
            }
        }
        if (offeredListingId == null && offeredDescription == null && errors.isEmpty()) {
            errors.add("Choose a listing to offer or describe what you can give in exchange.");
        }
        if (offeredDescription != null && offeredDescription.length() > OFFER_MAX) {
            errors.add("What you are offering must be " + OFFER_MAX + " characters or fewer.");
        }
        if (message != null && message.length() > MESSAGE_MAX) {
            errors.add("Your message must be " + MESSAGE_MAX + " characters or fewer.");
        }
        if (!errors.isEmpty()) return Outcome.fail(errors);

        long ownerId = asLong(listing.get("owner_user_id"));
        long requestId = exchanges.createRequest(listingId, userId, message, null, offeredListingId, offeredDescription);
        long conversationId = messages.create("request", listingId, requestId, userId, ownerId);
        StringBuilder first = new StringBuilder("Trade offer for \"").append(listing.get("title")).append("\": ");
        if (offeredDescription != null) first.append(offeredDescription);
        else first.append("one of my listings (see My Exchanges).");
        if (message != null) first.append("\n\n").append(message);
        messages.append(conversationId, userId, first.toString());
        notifications.create(ownerId, "trade_proposed", "New trade offer for " + listing.get("title"),
                profiles.displayName(userId) + " proposed a trade.", "request", requestId);
        return new Outcome(requestId, conversationId, List.of());
    }

    /** The owner accepts a request or trade: an exchange is reserved and the listing (and any traded listing) is reserved. */
    @Transactional
    public Outcome approve(long requestId, long ownerId) {
        if (profiles.isRestricted(ownerId, "no_exchanges")) {
            return Outcome.fail("A moderator has temporarily restricted your account from exchanges.");
        }
        Optional<Map<String, Object>> found = exchanges.requestForOwner(requestId, ownerId);
        if (found.isEmpty()) return Outcome.fail("That request could not be found.");
        Map<String, Object> r = found.get();
        if (!"pending".equals(r.get("request_status"))) return Outcome.fail("Only pending requests can be accepted.");
        if (!"active".equals(r.get("listing_status"))) {
            return Outcome.fail("This listing is " + r.get("listing_status") + ". Make it active again before accepting.");
        }
        if (Boolean.TRUE.equals(r.get("is_expired"))) return Outcome.fail("This listing has expired.");

        Integer available = asInt(r.get("quantity_available"));
        Integer asked = asInt(r.get("quantity_requested"));
        Integer quantity = asked != null ? asked : (available != null ? 1 : null);
        if (available != null && quantity != null && quantity > available) {
            return Outcome.fail("Only " + available + " left, but " + quantity + " were requested.");
        }

        long requesterId = asLong(r.get("requester_user_id"));
        long listingId = asLong(r.get("listing_id"));
        Long offeredListingId = r.get("offered_listing_id") == null ? null : asLong(r.get("offered_listing_id"));
        if (offeredListingId != null) {
            Optional<Map<String, Object>> offered = exchanges.listingForRequest(offeredListingId);
            if (offered.isEmpty() || !"active".equals(offered.get().get("listing_status"))
                    || asLong(offered.get().get("owner_user_id")) != requesterId) {
                return Outcome.fail("The listing offered in this trade is no longer available.");
            }
        }

        long exchangeId = exchanges.createExchange(listingId, ownerId, requesterId, requestId,
                asLong(r.get("fulfillment_method_id")), quantity);
        exchanges.approveRequest(requestId, ownerId);
        exchanges.updateListingAfterApproval(listingId, available == null ? null : available - quantity);
        if (offeredListingId != null) {
            exchanges.reserveOfferedListing(offeredListingId, requesterId);
        }

        Long conversationId = messages.conversationForRequest(requestId).orElse(null);
        if (conversationId != null) {
            messages.attachExchange(conversationId, exchangeId);
            messages.append(conversationId, ownerId, "✅ Accepted. \"" + r.get("title")
                    + "\" is reserved for you. Let's arrange pickup or drop-off here.");
        }
        boolean trade = offeredListingId != null || "trade".equals(r.get("listing_type"));
        notifications.create(requesterId, trade ? "exchange_reserved" : "request_approved",
                (trade ? "Trade accepted: " : "Request accepted: ") + r.get("title"),
                "The listing is reserved for you. Arrange the handoff in Messages.", "exchange", exchangeId);
        return new Outcome(exchangeId, conversationId, List.of());
    }

    @Transactional
    public Outcome decline(long requestId, long ownerId, String reason) {
        if (reason != null && reason.length() > REASON_MAX) {
            return Outcome.fail("The reason must be " + REASON_MAX + " characters or fewer.");
        }
        Optional<Map<String, Object>> found = exchanges.requestForOwner(requestId, ownerId);
        if (found.isEmpty()) return Outcome.fail("That request could not be found.");
        Map<String, Object> r = found.get();
        if (exchanges.declineRequest(requestId, ownerId, reason) == 0) {
            return Outcome.fail("Only pending requests can be declined.");
        }
        long requesterId = asLong(r.get("requester_user_id"));
        Long conversationId = messages.conversationForRequest(requestId).orElse(null);
        if (conversationId != null) {
            messages.append(conversationId, ownerId, "Declined." + (reason != null ? " " + reason : ""));
        }
        notifications.create(requesterId, "request_declined", "Request declined: " + r.get("title"),
                reason, "request", requestId);
        return new Outcome(requestId, conversationId, List.of());
    }

    /** The requester takes back a pending request or trade offer. */
    @Transactional
    public Outcome withdraw(long requestId, long requesterId) {
        if (exchanges.withdrawRequest(requestId, requesterId) == 0) {
            return Outcome.fail("Only your pending requests can be withdrawn.");
        }
        Long conversationId = messages.conversationForRequest(requestId).orElse(null);
        if (conversationId != null) {
            messages.append(conversationId, requesterId, "I withdrew this request.");
        }
        return new Outcome(requestId, conversationId, List.of());
    }

    // ---------------------------------------------------------------- Complete Exchange

    /** Either person marks a reserved exchange done; the listing leaves the public feed when nothing is left. */
    @Transactional
    public Outcome complete(long exchangeId, long userId) {
        Optional<Map<String, Object>> found = exchanges.exchangeForParticipant(exchangeId, userId);
        if (found.isEmpty()) return Outcome.fail("That exchange could not be found.");
        Map<String, Object> e = found.get();
        if (exchanges.completeExchange(exchangeId, userId) == 0) {
            return Outcome.fail("Only reserved exchanges can be marked completed.");
        }
        long requestId = asLong(e.get("request_id"));
        exchanges.markRequestFulfilled(requestId);
        exchanges.completeListingIfDone(asLong(e.get("listing_id")));
        if (e.get("offered_listing_id") != null) {
            exchanges.completeOfferedListing(asLong(e.get("offered_listing_id")));
        }
        long otherId = other(e, userId);
        Long conversationId = messages.conversationForRequest(requestId).orElse(null);
        if (conversationId != null) {
            messages.append(conversationId, userId, "🎉 Marked this exchange as completed. Thank you!");
        }
        notifications.create(otherId, "exchange_completed", "Exchange completed: " + e.get("title"),
                "You can now rate and review this exchange.", "exchange", exchangeId);
        return new Outcome(exchangeId, conversationId, List.of());
    }

    /** Either person calls off a reserved exchange; the listing goes back in the feed. */
    @Transactional
    public Outcome cancel(long exchangeId, long userId, String reason) {
        if (reason != null && reason.length() > REASON_MAX) {
            return Outcome.fail("The reason must be " + REASON_MAX + " characters or fewer.");
        }
        Optional<Map<String, Object>> found = exchanges.exchangeForParticipant(exchangeId, userId);
        if (found.isEmpty()) return Outcome.fail("That exchange could not be found.");
        Map<String, Object> e = found.get();
        if (exchanges.cancelExchange(exchangeId, reason) == 0) {
            return Outcome.fail("Only reserved exchanges can be cancelled.");
        }
        long requestId = asLong(e.get("request_id"));
        exchanges.markRequestWithdrawn(requestId);
        exchanges.reopenListing(asLong(e.get("listing_id")), asInt(e.get("quantity")));
        if (e.get("offered_listing_id") != null) {
            exchanges.reopenOfferedListing(asLong(e.get("offered_listing_id")));
        }
        long otherId = other(e, userId);
        Long conversationId = messages.conversationForRequest(requestId).orElse(null);
        if (conversationId != null) {
            messages.append(conversationId, userId, "Cancelled this exchange." + (reason != null ? " " + reason : ""));
        }
        notifications.create(otherId, "exchange_cancelled", "Exchange cancelled: " + e.get("title"),
                reason, "exchange", exchangeId);
        return new Outcome(exchangeId, conversationId, List.of());
    }

    // ---------------------------------------------------------------- Rate and Review Exchange

    @Transactional
    public Outcome review(long exchangeId, long userId, String overallText, String reliabilityText,
                          String friendlinessText, String comment) {
        Optional<Map<String, Object>> found = exchanges.reviewableExchange(exchangeId, userId);
        if (found.isEmpty()) return Outcome.fail("You can only review a completed exchange you took part in.");
        Map<String, Object> x = found.get();
        if (Boolean.TRUE.equals(x.get("reviewed"))) return Outcome.fail("You already reviewed this exchange.");

        List<String> errors = new ArrayList<>();
        Integer overall = rating(overallText);
        if (overall == null) errors.add("Choose an overall rating from 1 to 5 stars.");
        Integer reliability = reliabilityText == null ? null : rating(reliabilityText);
        if (reliabilityText != null && reliability == null) errors.add("Reliability must be 1 to 5 stars.");
        Integer friendliness = friendlinessText == null ? null : rating(friendlinessText);
        if (friendlinessText != null && friendliness == null) errors.add("Friendliness must be 1 to 5 stars.");
        if (comment != null && comment.length() > COMMENT_MAX) {
            errors.add("Your comment must be " + COMMENT_MAX + " characters or fewer.");
        }
        if (!errors.isEmpty()) return Outcome.fail(errors);

        long revieweeId = asLong(x.get("reviewee_id"));
        long reviewId = exchanges.createReview(exchangeId, userId, revieweeId, overall, reliability, friendliness, comment);
        if (reviewId == 0) return Outcome.fail("You already reviewed this exchange.");
        notifications.create(revieweeId, "review_received", "New review for " + x.get("listing_title"),
                profiles.displayName(userId) + " rated you " + overall + " out of 5.", "review", reviewId);
        return new Outcome(reviewId, null, List.of());
    }

    // ---------------------------------------------------------------- helpers

    /** Checks the listing can be requested by this user right now; adds a reason to errors when not. */
    private Optional<Map<String, Object>> checkListingOpenTo(long listingId, long userId, List<String> errors) {
        if (profiles.isRestricted(userId, "no_exchanges")) {
            errors.add("A moderator has temporarily restricted your account from requests and exchanges.");
            return Optional.empty();
        }
        Optional<Map<String, Object>> found = exchanges.listingForRequest(listingId);
        if (found.isEmpty()) {
            errors.add("That listing could not be found.");
            return Optional.empty();
        }
        Map<String, Object> l = found.get();
        if (asLong(l.get("owner_user_id")) == userId) {
            errors.add("This is your own listing.");
        } else if (!"active".equals(l.get("listing_status")) || Boolean.TRUE.equals(l.get("is_expired"))) {
            errors.add("This listing is no longer available.");
        } else if (!"active".equals(l.get("owner_status"))
                || (l.get("organization_id") != null && !"approved".equals(l.get("approval_status")))) {
            errors.add("This listing is not available right now.");
        } else if (exchanges.openRequestBy(listingId, userId).isPresent()) {
            errors.add("You already have an open request for this listing. Check My Exchanges.");
        }
        return errors.isEmpty() ? found : Optional.empty();
    }

    private static long other(Map<String, Object> exchange, long userId) {
        long provider = asLong(exchange.get("provider_user_id"));
        return provider == userId ? asLong(exchange.get("receiver_user_id")) : provider;
    }

    private static Integer rating(String text) {
        Integer n = whole(text);
        return n != null && n >= 1 && n <= 5 ? n : null;
    }

    static Integer whole(String text) {
        if (text == null) return null;
        try {
            return Integer.valueOf(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Integer asInt(Object o) {
        return o == null ? null : ((Number) o).intValue();
    }

    static long asLong(Object o) {
        return ((Number) o).longValue();
    }
}
