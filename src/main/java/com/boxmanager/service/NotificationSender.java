package com.boxmanager.service;

import com.boxmanager.model.Member;

/** Sends a message to a member. The only implementation today is {@link ConsoleNotificationSender}. */
public interface NotificationSender {

    String CHANNEL_REMINDER = "REMINDER";
    String CHANNEL_WAITLIST_PROMOTION = "WAITLIST_PROMOTION";
    String CHANNEL_SESSION_CANCELLED = "SESSION_CANCELLED";

    void send(Member recipient, String channel, String message);
}
