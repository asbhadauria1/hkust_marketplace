package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.PasswordHasher;
import com.hkust.marketplace.security.PasswordPolicy;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;

import java.util.ArrayList;
import java.util.List;

/** Registration (Tasks 1.1, 2.1) and role-checked login (Tasks 1.2, 2.2, 3.1). */
public final class AuthService {
    private final Services s;

    AuthService(Services s) { this.s = s; }

    /**
     * Registration form. residenceHall is used for buyers; bio and meetupLocations for sellers.
     * Admins cannot register.
     */
    public record Registration(UserRole role, String username, String fullName, String password,
                               String confirmPassword, String residenceHall, String bio,
                               List<MeetupLocation> meetupLocations) { }

    /** Creates a buyer or seller account. Throws ValidationException listing every problem. */
    public User register(Registration form) {
        if (form.role() == UserRole.ADMIN) throw new ServiceException("Admin accounts cannot be registered.");
        List<String> errors = new ArrayList<>();
        String username = Validate.username(errors, form.username());
        boolean usernameValid = errors.isEmpty();
        String fullName = Validate.required(errors, form.fullName(), "Full name", AppConfig.FULL_NAME_MAX);
        String bio = Validate.optional(errors, form.bio(), "Bio", AppConfig.BIO_MAX);
        String password = form.password() == null ? "" : form.password();
        if (password.isEmpty()) {
            errors.add("Password is required.");
        } else {
            List<String> unmet = PasswordPolicy.unmetRules(password);
            if (!unmet.isEmpty()) errors.add("Password is too weak. It needs " + String.join(", ", unmet) + ".");
            else if (!password.equals(form.confirmPassword())) errors.add("Passwords do not match.");
        }
        if (form.residenceHall() != null && !ResidenceHalls.ALL.contains(form.residenceHall())) {
            errors.add("Please choose a residence from the list.");
        }
        // A taken username is reported together with every other problem (UC-B01/UC-S01 A1).
        if (usernameValid && s.store.read(() -> s.store.user(username).isPresent())) errors.add(taken(username));
        Validate.throwIfAny(errors);
        String hash = PasswordHasher.hash(password); // slow: outside the lock
        return s.store.write(() -> {
            // Checked again under the lock, in case someone registered the name in the meantime.
            if (s.store.user(username).isPresent()) throw new ValidationException(taken(username));
            User user;
            if (form.role() == UserRole.BUYER) {
                Buyer b = new Buyer(username, fullName, hash, s.now());
                b.setResidenceHall(form.residenceHall());
                user = b;
            } else {
                Seller seller = new Seller(username, fullName, hash, s.now());
                seller.setBio(bio);
                seller.setPreferredMeetupLocations(form.meetupLocations());
                user = seller;
            }
            s.store.users().put(username, user);
            s.notifications().sendToAdmins(NotificationCategory.ACCOUNT, "New " + form.role().label().toLowerCase() + " registered",
                    fullName + " (@" + username + ") registered as a " + form.role().label().toLowerCase() + ".",
                    RelatedType.USER, username);
            return user;
        });
    }

    /**
     * Logs in through the given portal and returns the new session, the only way to get one; it is
     * accepted until {@link Session#end()} (logout). The same message is used for an unknown
     * username and a wrong password; the wrong-portal message is shown only after the password is
     * verified.
     */
    public Session login(String username, String password, UserRole portal) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new ServiceException("Please enter both your username and password.");
        }
        User user = s.store.read(() -> s.store.user(username.trim()).orElse(null));
        if (user == null || user.isDeleted() || !PasswordHasher.verify(password, user.getPasswordHash())) {
            throw new ServiceException("Username or password is incorrect.");
        }
        if (user.getRole() != portal) {
            throw new ServiceException("This is " + withArticle(user.getRole().label().toLowerCase()) + " account. "
                    + "Please use the " + user.getRole().label() + " login screen.");
        }
        if (!user.isActive()) {
            throw new ServiceException("This account has been deactivated. Please contact the administrator.");
        }
        return s.guard.issue(user);
    }

    private static String taken(String username) {
        return "Username \"" + username + "\" is already taken.";
    }

    /** "a buyer", "a seller", "an admin". */
    static String withArticle(String word) {
        return ("aeiou".indexOf(Character.toLowerCase(word.charAt(0))) >= 0 ? "an " : "a ") + word;
    }
}
