package com.boxmanager.model;

/**
 * The liability waiver and data-protection notice that every client accepts before booking (page {@code /terms}).
 * When the text changes, change {@link #CURRENT_VERSION}: everybody who signed an older version has to accept
 * again before their next booking.
 */
public final class Waiver {

    public static final String CURRENT_VERSION = "2026-12";
    public static final String CHANNEL_ONLINE = "online";
    public static final String CHANNEL_PAPER = "paper, recorded by reception";

    private Waiver() {
    }
}
