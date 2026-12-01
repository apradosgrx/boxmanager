package com.boxmanager.service;

import com.boxmanager.model.Member;

/** Sends a message to a member. The only implementation is {@link ConsoleNotificationSender}. */
public interface NotificationSender {

    String CHANNEL_REMINDER = "REMINDER";
    String CHANNEL_WAITLIST_PROMOTION = "WAITLIST_PROMOTION";
    String CHANNEL_SESSION_CANCELLED = "SESSION_CANCELLED";

    String CHANNEL_WELCOME = "WELCOME";
    String CHANNEL_BOOKING_CONFIRMED = "BOOKING_CONFIRMED";
    String CHANNEL_WAITLIST_JOINED = "WAITLIST_JOINED";
    String CHANNEL_BOOKING_CANCELLED = "BOOKING_CANCELLED";
    String CHANNEL_INVOICE_ISSUED = "INVOICE_ISSUED";
    String CHANNEL_INVOICE_OVERDUE = "INVOICE_OVERDUE";
    String CHANNEL_PAYMENT_RECEIVED = "PAYMENT_RECEIVED";
    String CHANNEL_PLAN_EXPIRING = "PLAN_EXPIRING";
    String CHANNEL_PASSWORD_RESET = "PASSWORD_RESET";
    String CHANNEL_MEMBERSHIP_CANCELLED = "MEMBERSHIP_CANCELLED";
    String CHANNEL_PLAN_RENEWED = "PLAN_RENEWED";
    String CHANNEL_INVOICE_DUE_SOON = "INVOICE_DUE_SOON";

    void send(Member recipient, String channel, String message);

    /** Same, with a file attached (e.g. the calendar entry of a booking). By default the file is ignored. */
    default void send(Member recipient, String channel, String message, String attachmentName, String attachment) {
        send(recipient, channel, message);
    }
}
