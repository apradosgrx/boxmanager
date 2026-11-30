package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.InvoiceNotFoundException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Payment;
import com.boxmanager.model.Role;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.InvoiceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceTest {

    private static final Long INVOICE_ID = 3L;

    @Mock private InvoiceRepository invoices;
    @Mock private AuditService audit;
    @Mock private PersonRepository users;
    @Mock private WaitlistService waitlist;
    @Mock private NotificationSender notifier;

    private InvoiceService service;
    private final Member member = member("Luis", unlimited());

    @BeforeEach
    void setUp() {
        service = new InvoiceService(invoices, audit, waitlist, notifier, new AccessControl(users), Fixtures.clock());
    }

    private Invoice invoice(String amount) {
        return new Invoice("INV-00001", member, new BigDecimal(amount), TODAY, TODAY.plusDays(14));
    }

    private Invoice overdueInvoice(String amount) {
        return new Invoice("INV-00099", member, new BigDecimal(amount), TODAY.minusDays(30), TODAY.minusDays(16));
    }

    @Test
    void recordPayment_reducesOutstandingAndWritesAudit() {
        // Arrange
        Long actor = actingAs(users, Role.FINANCE);
        Invoice invoice = invoice("90.00");
        when(invoices.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        // Act
        service.recordPayment(actor, INVOICE_ID, new BigDecimal("30.00"));

        // Assert
        assertThat(invoice.outstanding()).isEqualByComparingTo("60.00");
        verify(audit).record(eq("finance"), eq("PAYMENT_RECORDED"), anyString(),
                eq("outstanding 90.00"), contains("60.00"));
    }

    @Test
    void recordPayment_byReceptionist_throwsUnauthorized() {
        Long actor = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class,
                () -> service.recordPayment(actor, INVOICE_ID, BigDecimal.TEN));
    }

    @Test
    void recordPayment_moreThanOutstanding_throwsInvalidRequest() {
        Long actor = actingAs(users, Role.FINANCE);
        when(invoices.findById(INVOICE_ID)).thenReturn(Optional.of(invoice("10.00")));

        assertThrows(InvalidRequestException.class,
                () -> service.recordPayment(actor, INVOICE_ID, new BigDecimal("10.01")));
    }

    @Test
    void recordPayment_unknownInvoice_throwsNotFound() {
        Long actor = actingAs(users, Role.FINANCE);

        assertThrows(InvoiceNotFoundException.class,
                () -> service.recordPayment(actor, 404L, BigDecimal.ONE));
    }

    @Test
    void createInvoice_usesNextCodeAndFourteenDayTermAndAudits() {
        when(invoices.findHighestCode()).thenReturn(Optional.of("INV-00004"));
        when(invoices.save(any(Invoice.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Invoice created = service.createInvoice("receptionist", member, new BigDecimal("5.00"), "late cancellation");

        assertThat(created.getCode()).isEqualTo("INV-00005");
        assertThat(created.getDueDate()).isEqualTo(TODAY.plusDays(14));
        verify(audit).record(eq("receptionist"), eq("INVOICE_CREATED"), eq("Invoice INV-00005"),
                isNull(), contains("late cancellation"));
    }

    @Test
    void hasOverdueInvoice_unpaidInvoicePastDueDate_returnsTrue() {
        when(invoices.findByMemberOrderByIssueDateDesc(member)).thenReturn(List.of(invoice("5.00"), overdueInvoice("5.00")));

        assertThat(service.hasOverdueInvoice(member)).isTrue();
    }

    @Test
    void hasOverdueInvoice_paidOldInvoice_returnsFalse() {
        Invoice paid = overdueInvoice("5.00");
        paid.recordPayment(new BigDecimal("5.00"), TODAY.minusDays(20));
        when(invoices.findByMemberOrderByIssueDateDesc(member)).thenReturn(List.of(paid));

        assertThat(service.hasOverdueInvoice(member)).isFalse();
    }

    @Test
    void outstandingTotal_sumsWhatIsStillOwedAcrossInvoices() {
        Invoice partlyPaid = invoice("90.00");
        partlyPaid.recordPayment(new BigDecimal("30.00"), TODAY);
        when(invoices.findAll()).thenReturn(List.of(partlyPaid, invoice("5.00")));

        assertThat(service.outstandingTotal()).isEqualByComparingTo("65.00");
    }

    @Test
    void list_overdueFilter_returnsOnlyOverdueInvoices() {
        Long actor = actingAs(users, Role.FINANCE);
        Invoice overdue = overdueInvoice("20.00");
        when(invoices.findAllByOrderByIssueDateDesc()).thenReturn(List.of(invoice("5.00"), overdue));

        assertThat(service.list(actor, InvoiceFilter.OVERDUE)).containsExactly(overdue);
    }

    // ---------- a client pays their own invoice (simulated) ----------

    private Long loggedInAs(Member client) {
        when(users.findById(Fixtures.ACTOR_ID)).thenReturn(Optional.of(client));
        return Fixtures.ACTOR_ID;
    }

    @Test
    void payOwnInvoice_paysTheWholeOutstandingAmountAndAudits() {
        Long actor = loggedInAs(member);
        Invoice invoice = invoice("90.00");
        when(invoices.findById(INVOICE_ID)).thenReturn(Optional.of(invoice));

        Payment payment = service.payOwnInvoice(actor, INVOICE_ID);

        assertThat(payment.getAmount()).isEqualByComparingTo("90.00");
        assertThat(invoice.outstanding()).isEqualByComparingTo("0");
        verify(audit).record(eq(member.getAuditName()), eq("PAYMENT_RECORDED"), eq("Invoice INV-00001"),
                eq("outstanding 90.00"), contains("online demo payment"));
        verify(waitlist).retryFor(member);
    }

    @Test
    void payOwnInvoice_someoneElsesInvoice_throwsUnauthorized() {
        Long actor = loggedInAs(Fixtures.member("Eva", unlimited())); // a different client
        when(invoices.findById(INVOICE_ID)).thenReturn(Optional.of(invoice("90.00")));

        assertThrows(UnauthorizedActionException.class, () -> service.payOwnInvoice(actor, INVOICE_ID));
    }

    @Test
    void payOwnInvoice_alreadyPaid_throwsInvalidRequest() {
        Long actor = loggedInAs(member);
        Invoice paid = invoice("90.00");
        paid.recordPayment(new BigDecimal("90.00"), TODAY);
        when(invoices.findById(INVOICE_ID)).thenReturn(Optional.of(paid));

        assertThrows(InvalidRequestException.class, () -> service.payOwnInvoice(actor, INVOICE_ID));
    }

    @Test
    void payOwnInvoice_byStaff_throwsUnauthorized() {
        Long actor = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () -> service.payOwnInvoice(actor, INVOICE_ID));
    }

    // ---------- e-mails ----------

    @Test
    void createInvoice_emailsTheClient() {
        when(invoices.findHighestCode()).thenReturn(Optional.of("INV-00004"));
        when(invoices.save(any(Invoice.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.createInvoice("receptionist", member, new BigDecimal("5.00"), "late cancellation");

        verify(notifier).send(eq(member), eq(NotificationSender.CHANNEL_INVOICE_ISSUED), contains("INV-00005"));
    }

    @Test
    void recordPayment_emailsTheClient() {
        Long actor = actingAs(users, Role.FINANCE);
        when(invoices.findById(INVOICE_ID)).thenReturn(Optional.of(invoice("90.00")));

        service.recordPayment(actor, INVOICE_ID, new BigDecimal("40.00"));

        verify(notifier).send(eq(member), eq(NotificationSender.CHANNEL_PAYMENT_RECEIVED), contains("40.00"));
    }
}
