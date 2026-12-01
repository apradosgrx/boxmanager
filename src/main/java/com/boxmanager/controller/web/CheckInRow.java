package com.boxmanager.controller.web;

import com.boxmanager.model.BookingStatus;

/**
 * One booked client on the check-in page. {@code warning} is a short note for the receptionist (plan ended or
 * frozen, overdue invoice, waiver missing), or null when everything is fine.
 */
record CheckInRow(Long bookingId, String memberName, String memberCode, BookingStatus status, String warning) {
}
