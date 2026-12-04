package com.hn.heyneighbor.service;

import com.hn.heyneighbor.repository.StaffAdminRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Administrator: Manage Administrative Staff, the creating half.
 * Only staff roles can be created here. The new account is active, its email counts as verified,
 * and the temporary password is stored only as a bcrypt hash. Existing staff are managed on the
 * normal account page (status, role).
 */
@Service
public class StaffAdminService {

    public static final List<String> STAFF_ROLES = List.of("moderator", "support_coordinator", "administrator");
    static final int NAME_MAX = 100;
    static final int EMAIL_MAX = 255;
    static final int PASSWORD_MAX = 72;   // bcrypt ignores everything after 72 bytes
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** What the administrator typed. Blank text is already null. */
    public record NewStaff(String displayName, String email, String role, String password) {}

    public record Result(boolean ok, String message, List<String> errors) {
        static Result done(String message) { return new Result(true, message, List.of()); }
        static Result invalid(List<String> errors) { return new Result(false, null, errors); }
    }

    private final StaffAdminRepository staff;
    private final PasswordEncoder encoder;

    public StaffAdminService(StaffAdminRepository staff, PasswordEncoder encoder) {
        this.staff = staff;
        this.encoder = encoder;
    }

    public Result create(long adminId, NewStaff input) {
        List<String> errors = validate(input, staff.minPasswordLength());
        if (errors.isEmpty() && staff.emailTaken(input.email())) {
            errors.add("An account with that email already exists.");
        }
        if (errors.isEmpty() && !staff.roleExists(input.role())) {
            errors.add("That role does not exist.");
        }
        if (!errors.isEmpty()) {
            return Result.invalid(errors);
        }
        try {
            staff.create(input.role(), input.email().toLowerCase(), encoder.encode(input.password()),
                    input.displayName(), adminId);
        } catch (DuplicateKeyException e) {
            return Result.invalid(List.of("An account with that email already exists."));
        }
        return Result.done(input.displayName() + " was added as " + input.role().replace('_', ' ')
                + ". Give them the temporary password and ask them to keep it private.");
    }

    /** Every rule that needs no database. */
    static List<String> validate(NewStaff s, int minPassword) {
        List<String> errors = new ArrayList<>();
        if (s.displayName() == null) {
            errors.add("Enter the person's name.");
        } else if (s.displayName().length() > NAME_MAX) {
            errors.add("The name must be " + NAME_MAX + " characters or fewer.");
        }
        if (s.email() == null) {
            errors.add("Enter an email address.");
        } else if (s.email().length() > EMAIL_MAX || !EMAIL.matcher(s.email()).matches()) {
            errors.add("Enter a valid email address.");
        }
        if (s.role() == null || !STAFF_ROLES.contains(s.role())) {
            errors.add("Choose a staff role.");
        }
        if (s.password() == null || s.password().length() < minPassword) {
            errors.add("The temporary password must be at least " + minPassword + " characters.");
        } else if (s.password().length() > PASSWORD_MAX) {
            errors.add("The password must be " + PASSWORD_MAX + " characters or fewer.");
        }
        return errors;
    }
}
