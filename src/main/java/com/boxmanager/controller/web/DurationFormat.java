package com.boxmanager.controller.web;

import org.springframework.stereotype.Component;

/**
 * Used from the templates as {@code @durations}: shows a number of seconds as a race time,
 * e.g. 285 → "4:45" and 4890 → "1:21:30". Display only; the times are stored in seconds.
 */
@Component("durations")
public class DurationFormat {

    /** Accepts any number, because Thymeleaf's #aggregates.sum(...) returns a BigDecimal. */
    public String format(Number seconds) {
        if (seconds == null) {
            return "—";
        }
        long total = seconds.longValue();
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long secs = total % 60;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, minutes, secs)
                : String.format("%d:%02d", minutes, secs);
    }
}
