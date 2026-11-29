package com.boxmanager.dto;

import com.boxmanager.service.CancellationResult;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;

/** The cancelled booking, plus the late-fee invoice and promoted booking when there are any. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CancellationResponse(BookingResponse cancelled, InvoiceResponse lateFeeInvoice,
                                   BookingResponse promoted, String message) {

    public static CancellationResponse from(CancellationResult result, LocalDate today) {
        InvoiceResponse fee = result.lateFeeInvoice().map(i -> InvoiceResponse.from(i, today)).orElse(null);
        BookingResponse promoted = result.promoted().map(BookingResponse::from).orElse(null);
        StringBuilder message = new StringBuilder("Booking cancelled");
        result.lateFeeInvoice().ifPresent(i -> message.append("; late cancellation fee invoiced (")
                .append(i.getAmount()).append(" EUR)"));
        result.promoted().ifPresent(b -> message.append("; ").append(b.getMember().getFullName())
                .append(" was promoted from the waitlist"));
        return new CancellationResponse(BookingResponse.from(result.cancelled()), fee, promoted, message.toString());
    }
}
