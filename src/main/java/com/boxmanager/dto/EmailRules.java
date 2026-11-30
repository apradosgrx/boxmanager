package com.boxmanager.dto;

/**
 * The shape an e-mail address must have to be accepted. Bean Validation's {@code @Email} also accepts
 * {@code name@student}, which no mail server delivers to, so the forms use this pattern instead: some text, an
 * {@code @}, some text, a dot and an ending of at least two characters. An empty value passes the pattern on
 * purpose, so that a blank e-mail shows only the "must not be blank" message.
 */
final class EmailRules {

    static final String PATTERN = "^$|^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$";
    static final String MESSAGE = "must be a valid e-mail address, like name@example.com";

    private EmailRules() {
    }

    /** Forms trim what the user typed around a value, so " a@b.com " is accepted as "a@b.com". */
    static String strip(String value) {
        return value == null ? null : value.strip();
    }
}
