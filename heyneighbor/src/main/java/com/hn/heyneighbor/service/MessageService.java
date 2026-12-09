package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.CommunityListingRepository;
import com.hn.heyneighbor.repository.ExchangeRepository;
import com.hn.heyneighbor.repository.MessageRepository;
import com.hn.heyneighbor.repository.NotificationRepository;
import com.hn.heyneighbor.repository.ProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;

/** Messaging (All Roles): contact a listing owner and send messages in a conversation. */
@Service
public class MessageService {

    public static final int TEXT_MAX = 2000;

    /** The conversation to open, or a problem to show. */
    public record Sent(Long conversationId, String error) {
        public boolean ok() { return error == null; }
    }

    private final MessageRepository messages;
    private final CommunityListingRepository listings;
    private final NotificationRepository notifications;
    private final ProfileRepository profiles;
    private final ExchangeRepository exchanges;

    public MessageService(MessageRepository messages, CommunityListingRepository listings,
                          NotificationRepository notifications, ProfileRepository profiles,
                          ExchangeRepository exchanges) {
        this.messages = messages;
        this.listings = listings;
        this.notifications = notifications;
        this.profiles = profiles;
        this.exchanges = exchanges;
    }

    /** Shown when someone tries to message an organization before asking for anything. */
    public static final String PARTNER_REQUEST_FIRST =
            "Messages to community partners start with a request. Write your message in the request form and send it; "
            + "the organization will see it in their Messages and can reply.";

    /** Request Item or Service: "contact the listing owner". Reuses an earlier question thread about the same listing. */
    @Transactional
    public Sent contactOwner(long listingId, long userId) {
        Optional<Map<String, Object>> listing = listings.detail(listingId, userId);
        if (listing.isEmpty()) return new Sent(null, "That listing could not be found.");
        long ownerId = ((Number) listing.get().get("owner_user_id")).longValue();
        if (ownerId == userId) return new Sent(null, "This is your own listing.");

        // Community Partners talk with people through request conversations (PartnerMessageRepository shows only
        // conversation_type 'request'), so a partner's listing uses the request's conversation, never an inquiry.
        if (listing.get().get("organization_id") != null) {
            Optional<Map<String, Object>> req = exchanges.openRequestBy(listingId, userId);
            if (req.isEmpty()) return new Sent(null, PARTNER_REQUEST_FIRST);
            Object existing = req.get().get("conversation_id");
            if (existing != null) return new Sent(((Number) existing).longValue(), null);
            long requestId = ((Number) req.get().get("request_id")).longValue();
            return new Sent(messages.create("request", listingId, requestId, userId, ownerId), null);
        }

        long id = messages.findInquiry(listingId, userId, ownerId)
                .orElseGet(() -> messages.create("inquiry", listingId, null, userId, ownerId));
        return new Sent(id, null);
    }

    @Transactional
    public Sent send(long conversationId, long userId, String text) {
        if (text == null) return new Sent(conversationId, "Type a message first.");
        if (text.length() > TEXT_MAX) return new Sent(conversationId, "Messages must be " + TEXT_MAX + " characters or fewer.");
        if (profiles.isRestricted(userId, "no_messages")) {
            return new Sent(conversationId, "A moderator has temporarily restricted your account from sending messages.");
        }
        int number = messages.append(conversationId, userId, text);
        if (number == 0) return new Sent(conversationId, "This conversation is closed.");

        // one unread alert per conversation is enough; it clears when they open it
        messages.otherParticipant(conversationId, userId).ifPresent(otherId -> {
            if (!notifications.hasUnreadMessageAlert(otherId, conversationId)) {
                String preview = text.length() > 120 ? text.substring(0, 117) + "..." : text;
                notifications.create(otherId, "new_message", "New message from " + profiles.displayName(userId),
                        preview, "conversation", conversationId);
            }
        });
        return new Sent(conversationId, null);
    }
}
