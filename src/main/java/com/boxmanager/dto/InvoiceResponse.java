package com.boxmanager.dto;

import com.boxmanager.model.Invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record InvoiceResponse(Long id, String code, Long memberId, String memberCode, String memberName,
                              BigDecimal amount, BigDecimal paid, BigDecimal outstanding,
                              LocalDate issueDate, LocalDate dueDate, boolean overdue,
                              List<PaymentResponse> payments) {

    public static InvoiceResponse from(Invoice invoice, LocalDate today) {
        return new InvoiceResponse(invoice.getId(), invoice.getCode(), invoice.getMember().getId(),
                invoice.getMember().getMemberCode(), invoice.getMember().getFullName(), invoice.getAmount(),
                invoice.getPaidTotal(), invoice.outstanding(), invoice.getIssueDate(), invoice.getDueDate(),
                invoice.isOverdue(today), invoice.getPayments().stream().map(PaymentResponse::from).toList());
    }
}
