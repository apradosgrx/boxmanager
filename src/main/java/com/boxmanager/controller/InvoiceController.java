package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.InvoiceResponse;
import com.boxmanager.dto.PaymentRequest;
import com.boxmanager.model.Payment;
import com.boxmanager.service.InvoiceFilter;
import com.boxmanager.service.InvoiceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/invoices")
@Tag(name = "Billing")
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final Clock clock;

    public InvoiceController(InvoiceService invoiceService, Clock clock) {
        this.invoiceService = invoiceService;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "List invoices (FINANCE); filter = ALL, OPEN, OVERDUE or PAID")
    public List<InvoiceResponse> list(@ActingUser Long actorId,
                                      @RequestParam(defaultValue = "ALL") InvoiceFilter filter) {
        LocalDate today = LocalDate.now(clock);
        return invoiceService.list(actorId, filter).stream().map(i -> InvoiceResponse.from(i, today)).toList();
    }

    @GetMapping("/{id}")
    public InvoiceResponse get(@ActingUser Long actorId, @PathVariable Long id) {
        return InvoiceResponse.from(invoiceService.get(actorId, id), LocalDate.now(clock));
    }

    @PostMapping("/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a payment (FINANCE); cannot exceed the outstanding amount; audited")
    public InvoiceResponse pay(@ActingUser Long actorId, @PathVariable Long id,
                               @Valid @RequestBody PaymentRequest request) {
        Payment payment = invoiceService.recordPayment(actorId, id, request.amount());
        return InvoiceResponse.from(payment.getInvoice(), LocalDate.now(clock));
    }
}
