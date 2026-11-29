package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.InvoiceNotFoundException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Payment;
import com.boxmanager.model.Role;
import com.boxmanager.repository.InvoiceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

/** Invoices, payments and outstanding balances. Every change is written to the audit log. */
@Service
@Transactional
public class InvoiceService {

    static final int PAYMENT_TERM_DAYS = 14;

    private final InvoiceRepository invoices;
    private final AuditService audit;
    private final AccessControl access;
    private final Clock clock;

    public InvoiceService(InvoiceRepository invoices, AuditService audit, AccessControl access, Clock clock) {
        this.invoices = invoices;
        this.audit = audit;
        this.access = access;
        this.clock = clock;
    }

    /** Creates an invoice due in 14 days. Called by other services (plan sale, upgrade, late cancel). */
    public Invoice createInvoice(String actorName, Member member, BigDecimal amount, String reason) {
        LocalDate today = LocalDate.now(clock);
        String code = String.format("INV-%05d", invoices.count() + 1);
        Invoice invoice = invoices.save(new Invoice(code, member, amount, today, today.plusDays(PAYMENT_TERM_DAYS)));
        audit.record(actorName, "INVOICE_CREATED", "Invoice " + code, null,
                amount + " EUR for " + member.getMemberCode() + " (" + reason + ")");
        return invoice;
    }

    public Payment recordPayment(Long actorId, Long invoiceId, BigDecimal amount) {
        AppUser actor = access.require(actorId, Role.FINANCE);
        Invoice invoice = findInvoice(invoiceId);
        BigDecimal before = invoice.outstanding();
        Payment payment;
        try {
            payment = invoice.recordPayment(amount, LocalDate.now(clock));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
        invoices.save(invoice);
        audit.record(actor.getUsername(), "PAYMENT_RECORDED", "Invoice " + invoice.getCode(),
                "outstanding " + before, "outstanding " + invoice.outstanding() + " (paid " + amount + ")");
        return payment;
    }

    @Transactional(readOnly = true)
    public boolean hasOverdueInvoice(Member member) {
        LocalDate today = LocalDate.now(clock);
        return invoices.findByMemberOrderByIssueDateDesc(member).stream()
                .anyMatch(invoice -> invoice.isOverdue(today));
    }

    @Transactional(readOnly = true)
    public List<Invoice> list(Long actorId, InvoiceFilter filter) {
        access.require(actorId, Role.FINANCE);
        LocalDate today = LocalDate.now(clock);
        Predicate<Invoice> matches = switch (filter == null ? InvoiceFilter.ALL : filter) {
            case ALL -> invoice -> true;
            case OPEN -> invoice -> invoice.outstanding().signum() > 0;
            case OVERDUE -> invoice -> invoice.isOverdue(today);
            case PAID -> invoice -> invoice.outstanding().signum() == 0;
        };
        return invoices.findAllByOrderByIssueDateDesc().stream().filter(matches).toList();
    }

    @Transactional(readOnly = true)
    public Invoice get(Long actorId, Long invoiceId) {
        access.require(actorId, Role.FINANCE);
        return findInvoice(invoiceId);
    }

    /** Invoices of one member, for the member detail page (reception and finance). */
    @Transactional(readOnly = true)
    public List<Invoice> listForMember(Long actorId, Member member) {
        access.require(actorId, Role.RECEPTIONIST, Role.FINANCE);
        return invoices.findByMemberOrderByIssueDateDesc(member);
    }

    @Transactional(readOnly = true)
    public BigDecimal outstandingTotal() {
        return invoices.findAll().stream()
                .map(Invoice::outstanding)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Invoice findInvoice(Long invoiceId) {
        return invoices.findById(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found: " + invoiceId));
    }
}
