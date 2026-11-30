package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.model.Member;
import com.boxmanager.model.PasswordResetToken;
import com.boxmanager.model.Person;
import com.boxmanager.repository.PasswordResetTokenRepository;
import com.boxmanager.repository.PersonRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

/**
 * "I forgot my password" for clients. The client types their e-mail; if it belongs to an account they get an
 * e-mail with a one-time link (valid for one hour). Nobody is logged in, so there is no acting user. The answer
 * on the page is always the same, whether the e-mail exists or not, so nobody can use the page to find out who
 * has an account.
 */
@Service
@Transactional
public class PasswordResetService {

    static final Duration VALIDITY = Duration.ofHours(1);
    private static final int TOKEN_BYTES = 32;

    private final PersonRepository people;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final NotificationSender notifier;
    private final Clock clock;
    private final String publicUrl;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(PersonRepository people, PasswordResetTokenRepository tokens,
                                PasswordEncoder passwordEncoder, NotificationSender notifier, Clock clock,
                                @Value("${boxmanager.public-url:http://localhost:8080}") String publicUrl) {
        this.people = people;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.notifier = notifier;
        this.clock = clock;
        this.publicUrl = publicUrl;
    }

    /** Sends the reset link when {@code email} belongs to a client account; does nothing otherwise. */
    public void requestReset(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        Optional<Person> account = people.findByUsernameIgnoreCase(email.trim());
        if (account.isEmpty() || !(account.get() instanceof Member member)) {
            return; // staff accounts are reset by the administrator
        }
        tokens.findByPersonAndUsedFalse(member).forEach(PasswordResetToken::markUsed); // older links stop working
        String token = HexFormat.of().formatHex(randomBytes());
        LocalDateTime expires = LocalDateTime.now(clock).plus(VALIDITY);
        tokens.save(new PasswordResetToken(token, member, expires));
        notifier.send(member, NotificationSender.CHANNEL_PASSWORD_RESET, "We received a request to reset your password. "
                + "Open this link to choose a new one (it works once and for one hour): " + publicUrl
                + "/reset-password?token=" + token + " . If you did not ask for it, ignore this e-mail: nothing changes.");
    }

    /** True when the link can still be used: shown before the new-password form. */
    @Transactional(readOnly = true)
    public boolean isValid(String token) {
        return token != null && tokens.findByToken(token)
                .filter(found -> found.isUsableAt(LocalDateTime.now(clock))).isPresent();
    }

    /** Sets the new password and uses up the link. */
    public void reset(String token, String newPassword) {
        PasswordResetToken found = tokens.findByToken(token == null ? "" : token)
                .filter(t -> t.isUsableAt(LocalDateTime.now(clock)))
                .orElseThrow(() -> new InvalidRequestException("This link is not valid any more. Ask for a new one."));
        MemberService.requireValidPassword(newPassword);
        Person person = found.getPerson();
        person.assignLogin(person.getUsername(), passwordEncoder.encode(newPassword));
        people.save(person);
        found.markUsed();
    }

    private byte[] randomBytes() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return bytes;
    }
}
