package com.boxmanager.service;

import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.DropIn;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Role;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.memberWithoutMembership;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Which memberships renew by themselves, and what a renewal does. "Today" is 2026-06-15. */
@ExtendWith(MockitoExtension.class)
class RenewalServiceTest {

    @Mock private MemberRepository members;
    @Mock private InvoiceService invoiceService;
    @Mock private WaitlistService waitlist;
    @Mock private NotificationSender notifier;
    @Mock private AuditService audit;
    @Mock private PersonRepository users;

    private RenewalService service;

    @BeforeEach
    void setUp() {
        service = new RenewalService(members, invoiceService, waitlist, notifier, audit, new AccessControl(users),
                Fixtures.clock(), true);
    }

    /** A member whose monthly plan ended yesterday and used 4 classes. */
    private Member endedYesterday() {
        Member member = memberWithoutMembership("Eva");
        member.setMembership(new Membership(unlimited(), TODAY.minusDays(30), TODAY.minusDays(1)));
        member.getMembership().consumeCredit();
        return member;
    }

    @Test
    void renewDue_startsANewMonthInvoicesItTellsTheClientAndFreesTheWaitlist() {
        Member eva = endedYesterday();
        when(members.findAll()).thenReturn(List.of(eva));
        Invoice invoice = new Invoice("INV-00007", eva, new BigDecimal("90.00"), TODAY, TODAY.plusDays(14));
        when(invoiceService.createInvoice(anyString(), eq(eva), eq(new BigDecimal("90.00")), contains("automatic renewal")))
                .thenReturn(invoice);

        int renewed = service.renewDue();

        assertThat(renewed).isEqualTo(1);
        Membership membership = eva.getMembership();
        assertThat(membership.getStartDate()).isEqualTo(TODAY);
        assertThat(membership.getEndDate()).isEqualTo(LocalDate.of(2026, 7, 14));
        assertThat(membership.getClassesUsed()).isZero();
        verify(members).save(eva);
        verify(audit).record(eq(RenewalService.SYSTEM), eq("PLAN_RENEWED"), anyString(), anyString(), contains("2026-07-14"));
        verify(notifier).send(eq(eva), eq(NotificationSender.CHANNEL_PLAN_RENEWED), contains("2026-06-29"));
        verify(waitlist).retryFor(eva);
    }

    @Test
    void renewDue_leavesAlonePlansThatRunCancelledFrozenSingleClassOrMissing() {
        Member running = member("Run", unlimited());                       // ends June 30
        Member cancelled = endedYesterday();
        cancelled.getMembership().cancelAtPeriodEnd(TODAY.minusDays(5).atStartOfDay(), "Other");
        Member frozen = endedYesterday();
        frozen.getMembership().freeze();
        Member dropIn = memberWithoutMembership("Drop");
        dropIn.setMembership(new Membership(new DropIn("Drop-In", new BigDecimal("15.00")), TODAY.minusDays(30), TODAY.minusDays(1)));
        Member nothing = memberWithoutMembership("None");
        when(members.findAll()).thenReturn(List.of(running, cancelled, frozen, dropIn, nothing));

        assertThat(service.renewDue()).isZero();

        verify(invoiceService, never()).createInvoice(any(), any(), any(), any());
        assertThat(cancelled.getMembership().getEndDate()).isEqualTo(TODAY.minusDays(1));
    }

    @Test
    void renewDue_runTwice_renewsOnlyOnce() {
        Member eva = endedYesterday();
        when(members.findAll()).thenReturn(List.of(eva));
        when(invoiceService.createInvoice(anyString(), any(), any(), anyString()))
                .thenReturn(new Invoice("INV-00007", eva, new BigDecimal("90.00"), TODAY, TODAY.plusDays(14)));

        assertThat(service.renewDue()).isEqualTo(1);
        assertThat(service.renewDue()).isZero();

        verify(invoiceService, org.mockito.Mockito.times(1)).createInvoice(anyString(), any(), any(), anyString());
    }

    @Test
    void renewIfEnabled_whenSwitchedOff_doesNothing() {
        RenewalService off = new RenewalService(members, invoiceService, waitlist, notifier, audit,
                new AccessControl(users), Fixtures.clock(), false);

        off.renewIfEnabled();

        verify(members, never()).findAll();
    }

    @Test
    void renewNow_byReceptionOrAdmin_works_byAClientOrCoach_isRefused() {
        when(members.findAll()).thenReturn(List.of());
        Long reception = actingAs(users, Role.RECEPTIONIST);
        assertThat(service.renewNow(reception)).isZero();
        Long admin = actingAs(users, Role.SYS_ADMIN);
        assertThat(service.renewNow(admin)).isZero();

        for (Role role : new Role[]{Role.CLIENT, Role.HYROX_COACH, Role.FINANCE}) {
            Long actor = actingAs(users, role);
            assertThrows(UnauthorizedActionException.class, () -> service.renewNow(actor), role.name());
        }
    }
}
