package com.hn.heyneighbor.controller;

import com.hn.heyneighbor.repository.CommunityListingRepository;
import com.hn.heyneighbor.repository.MessageRepository;
import com.hn.heyneighbor.repository.NotificationRepository;
import com.hn.heyneighbor.repository.ProfileRepository;
import com.hn.heyneighbor.security.CurrentUser;
import com.hn.heyneighbor.security.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

/**
 * Values every Community User page needs for the shared top bar (CommunityFragments :: top):
 * unread message and notification counts, the category chips and the distance choices.
 * Only applies to the Community User controllers.
 */
@ControllerAdvice(assignableTypes = {
        CommunityListingController.class, CommunityMyListingsController.class, CommunityExchangeController.class,
        CommunityMessageController.class, CommunityProfileController.class, CommunityNotificationController.class,
        CommunityReportController.class, CommunitySavedController.class})
public class CommunityModelAdvice {

    static final List<Integer> RADIUS_OPTIONS = List.of(5, 10, 25, 50);

    private final CommunityListingRepository listings;
    private final MessageRepository messages;
    private final NotificationRepository notifications;
    private final ProfileRepository profiles;

    public CommunityModelAdvice(CommunityListingRepository listings, MessageRepository messages,
                                NotificationRepository notifications, ProfileRepository profiles) {
        this.listings = listings;
        this.messages = messages;
        this.notifications = notifications;
        this.profiles = profiles;
    }

    @ModelAttribute
    public void topBar(HttpServletRequest request, Model model) {
        SessionUser user = CurrentUser.get(request);
        model.addAttribute("meId", user == null ? 0L : user.userId());
        model.addAttribute("meAvatar", user == null ? null : profiles.avatarOf(user.userId()));
        model.addAttribute("radiusOptions", RADIUS_OPTIONS);
        model.addAttribute("categories", ListingStyle.decorateCategories(listings.categories()));
        model.addAttribute("unreadMessages", user == null ? 0L : messages.unreadTotal(user.userId()));
        model.addAttribute("unreadNotifications", user == null ? 0L : notifications.unreadCount(user.userId()));
    }
}
