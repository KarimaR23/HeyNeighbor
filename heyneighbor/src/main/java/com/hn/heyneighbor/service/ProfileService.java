package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.ProfileRepository;
import com.hn.heyneighbor.repository.ProfileRepository.ProfileUpdate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Profile Management (All Roles) for Community Users: name, contact, avatar, bio and location. */
@Service
public class ProfileService {

    public static final List<Integer> RADIUS_OPTIONS = List.of(5, 10, 25, 50);
    private static final Pattern ZIP = Pattern.compile("\\d{5}(-\\d{4})?");
    private static final Pattern PHONE = Pattern.compile("[0-9 ()+.-]{7,20}");

    public record Form(String displayName, String phone, String bio, String city, String state, String postalCode,
                       String radius, String latitude, String longitude) {
    }

    private final ProfileRepository profiles;
    private final ListingPhotoStorage photos;

    public ProfileService(ProfileRepository profiles, ListingPhotoStorage photos) {
        this.profiles = profiles;
        this.photos = photos;
    }

    /** Saves the profile and returns problems to show; empty means saved. */
    public List<String> update(long userId, Form f, MultipartFile avatar) {
        List<String> errors = new ArrayList<>();
        if (f.displayName() == null || f.displayName().length() < 2 || f.displayName().length() > 100) {
            errors.add("Your display name must be between 2 and 100 characters.");
        }
        if (f.phone() != null && !PHONE.matcher(f.phone()).matches()) {
            errors.add("Enter a phone number using digits, spaces, dashes or parentheses (7 to 20 characters).");
        }
        if (f.bio() != null && f.bio().length() > 1000) errors.add("Your bio must be 1000 characters or fewer.");
        if (f.city() != null && f.city().length() > 100) errors.add("City must be 100 characters or fewer.");
        if (f.state() != null && f.state().length() > 50) errors.add("State must be 50 characters or fewer.");
        if (f.postalCode() != null && !ZIP.matcher(f.postalCode()).matches()) {
            errors.add("Enter a 5-digit ZIP code (or ZIP+4).");
        }
        Integer radius = null;
        if (f.radius() != null) {
            try {
                radius = Integer.valueOf(f.radius());
            } catch (NumberFormatException e) {
                radius = -1;
            }
            if (!RADIUS_OPTIONS.contains(radius)) errors.add("Choose a search distance from the list.");
        }
        BigDecimal lat = decimal(f.latitude());
        BigDecimal lon = decimal(f.longitude());
        if ((f.latitude() != null || f.longitude() != null)
                && (lat == null || lon == null || lat.abs().compareTo(BigDecimal.valueOf(90)) > 0
                    || lon.abs().compareTo(BigDecimal.valueOf(180)) > 0)) {
            errors.add("Your location could not be read. Try \"Use my current location\" again.");
        }

        List<MultipartFile> chosen = ListingPhotoStorage.chosen(avatar == null ? null : List.of(avatar));
        errors.addAll(photos.check(chosen));
        if (!errors.isEmpty()) return errors;

        String avatarPath = null;
        if (!chosen.isEmpty()) {
            try {
                avatarPath = photos.save(chosen).get(0);
            } catch (IOException e) {
                return List.of("Your profile picture could not be saved. Please try again.");
            }
        }
        profiles.update(userId, new ProfileUpdate(f.displayName(), f.phone(), f.bio(), f.city(), f.state(),
                f.postalCode(), radius, lat == null ? null : lat.setScale(6, java.math.RoundingMode.HALF_UP),
                lon == null ? null : lon.setScale(6, java.math.RoundingMode.HALF_UP), avatarPath));
        return List.of();
    }

    private static BigDecimal decimal(String text) {
        if (text == null) return null;
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
