package com.boxmanager.controller.web;

import com.boxmanager.dto.SessionResponse;

/**
 * One class on the client's schedule, with what that client can do with it.
 *
 * @param state            see {@link State}
 * @param bookingId        the client's own booking in this class (BOOKED or WAITLISTED), else null
 * @param waitlistPosition place in the queue when WAITLISTED, else null
 * @param cancelQuestion   the text asked before cancelling (mentions the fee when it is late), else null
 */
record ClientSession(SessionResponse session, State state, Long bookingId, Integer waitlistPosition,
                     String cancelQuestion) {

    /** What the client sees on the card: OPEN = "Book", FULL = "Join the waitlist", CLOSED = nothing to do. */
    enum State { BOOKED, WAITLISTED, OPEN, FULL, CLOSED }
}
