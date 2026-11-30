package com.boxmanager.dto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The password rule: not blank, 8 to 72 characters, at most 72 bytes in UTF-8. */
class ValidPasswordValidatorTest {

    private static final String EMOJI = "\uD83D\uDCAA"; // one character, 4 bytes

    @Test
    void blankOrMissing_mustNotBeBlank() {
        assertThat(ValidPasswordValidator.problem(null)).contains("must not be blank");
        assertThat(ValidPasswordValidator.problem("")).contains("must not be blank");
        assertThat(ValidPasswordValidator.problem("          ")).contains("must not be blank");
    }

    @Test
    void tooShortOrTooLongInCharacters_isRefused() {
        assertThat(ValidPasswordValidator.problem("1234567")).contains("must have between 8 and 72 characters");
        assertThat(ValidPasswordValidator.problem("a".repeat(73))).contains("must have between 8 and 72 characters");
    }

    @Test
    void eightToSeventyTwoPlainCharacters_isFine() {
        assertThat(ValidPasswordValidator.problem("12345678")).isEmpty();
        assertThat(ValidPasswordValidator.problem("a".repeat(72))).isEmpty();
    }

    @Test
    void emojis_areCountedInBytesNotCharacters() {
        assertThat(ValidPasswordValidator.problem(EMOJI.repeat(18))).isEmpty(); // 72 bytes
        assertThat(ValidPasswordValidator.problem(EMOJI.repeat(19))).hasValueSatisfying(
                message -> assertThat(message).contains("at most 72 bytes"));
        assertThat(ValidPasswordValidator.problem(EMOJI.repeat(30))).isPresent();
    }

    @Test
    void accentedLetters_takeTwoBytes() {
        assertThat(ValidPasswordValidator.problem("\u00E1".repeat(36))).isEmpty();      // 72 bytes
        assertThat(ValidPasswordValidator.problem("\u00E1".repeat(37))).isPresent();    // 74 bytes
    }
}
