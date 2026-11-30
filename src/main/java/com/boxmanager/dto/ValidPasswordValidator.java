package com.boxmanager.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * The password rules, in one place. The forms use it through {@link ValidPassword}; the services call
 * {@link #problem(String)} directly, so every way of choosing a password (sign-up, change, reset) follows the
 * same rules and shows one clear message instead of a stack trace.
 */
public class ValidPasswordValidator implements ConstraintValidator<ValidPassword, String> {

    public static final int MIN_CHARACTERS = 8;
    /** BCrypt reads at most 72 bytes of the password. */
    public static final int MAX_BYTES = 72;

    /** What is wrong with the password, as the end of a sentence ("must ..."), or empty when it is fine. */
    public static Optional<String> problem(String password) {
        if (password == null || password.isBlank()) {
            return Optional.of("must not be blank");
        }
        int characters = password.codePointCount(0, password.length());
        if (characters < MIN_CHARACTERS || characters > MAX_BYTES) {
            return Optional.of("must have between " + MIN_CHARACTERS + " and " + MAX_BYTES + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.of("must be at most " + MAX_BYTES + " bytes long (emojis and accented letters count as 2 to 4 each)");
        }
        return Optional.empty();
    }

    @Override
    public boolean isValid(String password, ConstraintValidatorContext context) {
        Optional<String> problem = problem(password);
        if (problem.isPresent()) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(problem.get()).addConstraintViolation();
            return false;
        }
        return true;
    }
}
