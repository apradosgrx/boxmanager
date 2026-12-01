package com.boxmanager.controller.web;

import com.boxmanager.dto.SessionResponse;

import java.util.List;

/** A class of today with the clients booked into it, for the check-in page. */
record CheckInSession(SessionResponse session, List<CheckInRow> rows, long arrived, long booked) {
}
