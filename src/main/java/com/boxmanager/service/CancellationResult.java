package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.Invoice;

import java.util.Optional;

/**
 * What happened when a booking was cancelled: the cancelled booking, the late-cancel invoice
 * (only for late cancellations) and the waitlisted booking that was promoted (if any).
 */
public record CancellationResult(Booking cancelled, Optional<Invoice> lateFeeInvoice, Optional<Booking> promoted) {
}
