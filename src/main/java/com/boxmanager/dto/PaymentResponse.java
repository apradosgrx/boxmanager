package com.boxmanager.dto;

import com.boxmanager.model.Payment;

import java.math.BigDecimal;
import java.time.LocalDate;

public record PaymentResponse(Long id, BigDecimal amount, LocalDate paymentDate) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getAmount(), payment.getPaymentDate());
    }
}
