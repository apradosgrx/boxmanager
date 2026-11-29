package com.boxmanager.controller.web;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Formatting for the success messages that controllers put in flash attributes. */
final class WebFormat {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH);

    private WebFormat() {
    }

    static String euros(BigDecimal amount) {
        return "€" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static String when(LocalDateTime dateTime) {
        return WHEN.format(dateTime);
    }
}
