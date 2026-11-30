package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.InvoiceNotFoundException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Payment;
import com.boxmanager.model.Person;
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
    private final WaitlistService waitlist;
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;

    public InvoiceService(InvoiceRepository invoices, AuditService audit, WaitlistService waitlist,
                          NotificationSender notifier, AccessControl access, Clock clock) {
        this.invoices = invoices;
        this.audit = audit;
        this.waitlist = waitlist;
        this.notifier = notifier;
        this.access = access;
        this.clock = clock;
    }

    /** Creates an invoice due in 14 days. Called by other services (plan sale, upgrade, late cancel). */
    public Invoice createInvoice(String actorName, Member member, BigDecimal amount, String reason) {
        LocalDate today = LocalDate.now(clock);
        long next = invoices.findHighestCode()
                .map(highest -> Long.parseLong(highest.substring("INV-".length())) + 1)
                .orElse(1L);
        String code = String.format("INV-%05d", next);
        Invoice invoice = invoices.save(new Invoice(code, member, amount, today, today.plusDays(PAYMENT_TERM_DAYS)));
        audit.record(actorName, "INVOICE_CREATED", "Invoice " + code, null,
                amount + " EUR for " + member.getMemberCode() + " (" + reason + ")");
        notifier.send(member, NotificationSender.CHANNEL_INVOICE_ISSUED, "Invoice " + code + " for " + amount
                + " EUR (" + reason + ") was issued. It is due on " + invoice.getDueDate()
                + ". You can pay it in \"My invoices\".");
        return invoice;
    }

    /**
     * Records a payment (finance only). If it clears the member's last overdue invoice, they may book
     * again, so the waitlists they are on are filled again ({@link WaitlistService#retryFor}).
     */
    public Payment recordPayment(Long actorId, Long invoiceId, BigDecimal amount) {
        Person actor = access.requireBilling(actorId);
        return applyPayment(actor, findInvoice(invoiceId), amount, "");
    }

    /**
     * A client pays the full outstanding amount of one of their own invoices on the website. There is no real
     * payment provider: this is a simulated card payment, recorded and audited like any other payment.
     */
    public Payment payOwnInvoice(Long actorId, Long invoiceId) {
        Person actor = access.require(actorId, Role.CLIENT);
        Invoice invoice = findInvoice(invoiceId);
        if (!actor.canViewMember(invoice.getMember())) {
            throw new UnauthorizedActionException("You can only pay your own invoices");
        }
        if (invoice.outstanding().signum() == 0) {
            throw new InvalidRequestException("Invoice " + invoice.getCode() + " is already paid");
        }
        return applyPayment(actor, invoice, invoice.outstanding(), ", online demo payment");
    }

    private Payment applyPayment(Person actor, Invoice invoice, BigDecimal amount, String how) {
        BigDecimal before = invoice.outstanding();
        Payment payment;
        try {
            payment = invoice.recordPayment(amount, LocalDate.now(clock));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
        invoices.save(invoice);
        audit.record(actor.getAuditName(), "PAYMENT_RECORDED", "Invoice " + invoice.getCode(),
                "outstanding " + before, "outstanding " + invoice.outstanding() + " (paid " + amount + how + ")");
        notifier.send(invoice.getMember(), NotificationSender.CHANNEL_PAYMENT_RECEIVED, "We received " + amount
                + " EUR for invoice " + invoice.getCode() + ". Outstanding on this invoice: " + invoice.outstanding()
                + " EUR. Thank you!");
        waitlist.retryFor(invoice.getMember());
        return payment;
    }

    @Transactional(readOnly = true)
    public boolean hasOverdueInvoice(Member member) {
        return Invoice.anyOverdue(invoices.findByMemberOrderByIssueDateDesc(member), LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public List<Invoice> list(Long actorId, InvoiceFilter filter) {
        access.requireBilling(actorId);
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
        access.requireBilling(actorId);
        return findInvoice(invoiceId);
    }

    /** Invoices of one member: reception and finance (member detail page), or the client themself. */
    @Transactional(readOnly = true)
    public List<Invoice> listForMember(Long actorId, Member member) {
        Person actor = access.requireActor(actorId);
        boolean billingStaff = actor.getRole() == Role.RECEPTIONIST || actor.getRole() == Role.FINANCE;
        if (!billingStaff && !(actor.getRole() == Role.CLIENT && actor.canViewMember(member))) {
            throw new UnauthorizedActionException("Role " + actor.getRole() + " is not allowed to see these invoices");
        }
        return invoices.findByMemberOrderByIssueDateDesc(member);
    }

    /** Money received (payments) from {@code from} to {@code to}, both included. */
    @Transactional(readOnly = true)
    public BigDecimal paidBetween(LocalDate from, LocalDate to) {
        return invoices.findAll().stream()
                .flatMap(invoice -> invoice.getPayments().stream())
                .filter(payment -> !payment.getPaymentDate().isBefore(from) && !payment.getPaymentDate().isAfter(to))
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** How many invoices are unpaid and past their due date. */
    @Transactional(readOnly = true)
    public long overdueCount() {
        LocalDate today = LocalDate.now(clock);
        return invoices.findAll().stream().filter(invoice -> invoice.isOverdue(today)).count();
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
