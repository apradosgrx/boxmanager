package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.MonthlyUnlimited;
import com.boxmanager.model.Role;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.classPack;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.memberWithoutMembership;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@ExtendWith(MockitoExtension.class)
class MembershipServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long PLAN_ID = 9L;

    @Mock private MemberRepository members;
    @Mock private MembershipPlanRepository plans;
    @Mock private InvoiceService invoiceService;
    @Mock private AuditService audit;
    @Mock private PersonRepository users;
    @Mock private WaitlistService waitlist;
    @Mock private NotificationSender notifier;

    private MembershipService service;
    private final MembershipPlan premium = new MonthlyUnlimited("Premium", new BigDecimal("90.00"));

    @BeforeEach
    void setUp() {
        AccessControl access = new AccessControl(users);
        MemberService memberService = new MemberService(members, users, new BCryptPasswordEncoder(4), org.mockito.Mockito.mock(NotificationSender.class), access, Fixtures.clock());
        service = new MembershipService(members, plans, memberService, invoiceService, waitlist, notifier, audit, access, Fixtures.clock());
    }

    private Member existingMember(Member member) {
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        return member;
    }

    @Test
    void upgrade_15Of30DaysLeft_charges45AndInvoicesAndAudits() {
        // Arrange: today is June 15, membership ends June 30, new plan €90
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = existingMember(member("Luis", new MonthlyUnlimited("Basic", new BigDecimal("60.00"))));
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(premium));

        // Act
        BigDecimal charge = service.upgrade(actor, MEMBER_ID, PLAN_ID);

        // Assert
        assertThat(charge).isEqualByComparingTo("45.00");
        assertThat(member.getMembership().getPlan()).isSameAs(premium);
        verify(invoiceService).createInvoice("receptionist", member, new BigDecimal("45.00"), "upgrade to Premium");
        verify(audit).record(eq("receptionist"), eq("PLAN_UPGRADED"), anyString(), anyString(), anyString());
    }

    @Test
    void previewUpgrade_returnsChargeWithoutChangingPlanOrInvoicing() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        MembershipPlan basic = new MonthlyUnlimited("Basic", new BigDecimal("60.00"));
        Member member = existingMember(member("Luis", basic));
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(premium));

        BigDecimal charge = service.previewUpgrade(actor, MEMBER_ID, PLAN_ID);

        assertThat(charge).isEqualByComparingTo("45.00");
        assertThat(member.getMembership().getPlan()).isSameAs(basic);
        verify(invoiceService, never()).createInvoice(anyString(), any(), any(), anyString());
    }

    @Test
    void upgrade_memberWithoutMembership_throwsInvalidRequest() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        existingMember(memberWithoutMembership("Luis"));

        assertThrows(InvalidRequestException.class, () -> service.upgrade(actor, MEMBER_ID, PLAN_ID));
    }

    @Test
    void sellPlan_startsOneMonthMembershipAndInvoicesMonthlyPrice() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = existingMember(memberWithoutMembership("Luis"));
        MembershipPlan pack = classPack(10);
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(pack));

        Membership membership = service.sellPlan(actor, MEMBER_ID, PLAN_ID, null);

        assertThat(member.getMembership()).isSameAs(membership);
        assertThat(membership.getStartDate()).isEqualTo(TODAY);
        assertThat(membership.getEndDate()).isEqualTo(LocalDate.of(2026, 7, 14));
        verify(invoiceService).createInvoice(eq("receptionist"), eq(member), eq(new BigDecimal("80.00")), anyString());
    }

    @Test
    void freeze_byReceptionist_freezesMembership() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = existingMember(member("Luis", premium));

        service.freeze(actor, MEMBER_ID);

        assertThat(member.getMembership().isFrozen()).isTrue();
    }

    @Test
    void freeze_byFinance_throwsUnauthorized() {
        Long actor = actingAs(users, Role.FINANCE);

        assertThrows(UnauthorizedActionException.class, () -> service.freeze(actor, MEMBER_ID));
    }

    @Test
    void unfreeze_byReceptionist_reactivatesFrozenMembership() {
        // Arrange
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = existingMember(member("Luis", premium));
        member.getMembership().freeze();

        // Act
        Membership membership = service.unfreeze(actor, MEMBER_ID);

        // Assert
        assertThat(membership.isFrozen()).isFalse();
        verify(members).save(member);
    }

    @Test
    void unfreeze_byStrengthCoach_throwsUnauthorized() {
        Long actor = actingAs(users, Role.STRENGTH_COACH);

        assertThrows(UnauthorizedActionException.class, () -> service.unfreeze(actor, MEMBER_ID));
    }

    @Test
    void unfreeze_memberWithoutMembership_throwsInvalidRequest() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        existingMember(memberWithoutMembership("Luis"));

        assertThrows(InvalidRequestException.class, () -> service.unfreeze(actor, MEMBER_ID));
    }

    // ---------- a client buys and freezes their own plan ----------

    /** Makes {@code client} the logged-in person and returns their id (the test uses id 100 for the actor). */
    private Long loggedInAs(Member client) {
        when(users.findById(Fixtures.ACTOR_ID)).thenReturn(Optional.of(client));
        return Fixtures.ACTOR_ID;
    }

    @Test
    void sellPlan_clientWithoutPlan_buysForThemself() {
        Member client = existingMember(memberWithoutMembership("Eva"));
        Long actor = loggedInAs(client);
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(premium));

        Membership membership = service.sellPlan(actor, MEMBER_ID, PLAN_ID, null);

        assertThat(client.getMembership()).isSameAs(membership);
        verify(invoiceService).createInvoice(anyString(), eq(client), eq(new BigDecimal("90.00")), anyString());
    }

    @Test
    void sellPlan_clientWithAnActivePlan_isRefused() {
        Member client = existingMember(member("Eva", premium)); // June 1-30, unlimited: still active on June 15
        Long actor = loggedInAs(client);
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(premium));

        assertThrows(InvalidRequestException.class, () -> service.sellPlan(actor, MEMBER_ID, PLAN_ID, null));
        verify(invoiceService, never()).createInvoice(anyString(), any(), any(), anyString());
    }

    @Test
    void sellPlan_clientWhosePlanEnded_mayBuyAgain() {
        Member client = existingMember(memberWithoutMembership("Eva"));
        client.setMembership(new Membership(premium, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30)));
        Long actor = loggedInAs(client);
        when(plans.findById(PLAN_ID)).thenReturn(Optional.of(premium));

        Membership renewed = service.sellPlan(actor, MEMBER_ID, PLAN_ID, null);

        assertThat(renewed.getStartDate()).isEqualTo(TODAY);
    }

    @Test
    void sellPlan_clientForSomeoneElse_throwsUnauthorized() {
        existingMember(memberWithoutMembership("Luis"));
        Long actor = loggedInAs(memberWithoutMembership("Eva")); // another client

        assertThrows(UnauthorizedActionException.class, () -> service.sellPlan(actor, MEMBER_ID, PLAN_ID, null));
    }

    @Test
    void freeze_clientFreezesOwnPlan_butNotSomeoneElses() {
        Member client = existingMember(member("Eva", premium));
        Long actor = loggedInAs(client);

        assertThat(service.freeze(actor, MEMBER_ID).isFrozen()).isTrue();

        Member other = existingMember(member("Luis", premium));
        assertThrows(UnauthorizedActionException.class, () -> service.freeze(actor, MEMBER_ID));
        assertThat(other.getMembership().isFrozen()).isFalse();
    }

    // ---------- cancelling and keeping the membership ----------

    @Test
    void cancel_byTheClient_endsRenewalKeepsTheDatesAndTellsThem() {
        Member client = existingMember(member("Eva", premium)); // June 1-30, running on June 15
        Long actor = loggedInAs(client);

        Membership membership = service.cancel(actor, MEMBER_ID, "  Too expensive ");

        assertThat(membership.isCancelled()).isTrue();
        assertThat(membership.isAutoRenew()).isFalse();
        assertThat(membership.getCancelReason()).isEqualTo("Too expensive");
        assertThat(membership.getEndDate()).isEqualTo(LocalDate.of(2026, 6, 30)); // access until the end date
        verify(audit).record(anyString(), eq("MEMBERSHIP_CANCELLED"), anyString(), anyString(), org.mockito.ArgumentMatchers.contains("Too expensive"));
        verify(notifier).send(eq(client), eq(NotificationSender.CHANNEL_MEMBERSHIP_CANCELLED),
                org.mockito.ArgumentMatchers.contains("2026-06-30"));
    }

    @Test
    void cancel_byReception_works_withoutAReason() {
        Member client = existingMember(member("Eva", premium));
        Long actor = actingAs(users, Role.RECEPTIONIST);

        Membership membership = service.cancel(actor, MEMBER_ID, null);

        assertThat(membership.isCancelled()).isTrue();
        assertThat(membership.getCancelReason()).isNull();
    }

    @Test
    void cancel_twice_anEndedPlan_aSingleClass_orSomeoneElsesPlan_isRefused() {
        Member client = existingMember(member("Eva", premium));
        Long actor = loggedInAs(client);
        service.cancel(actor, MEMBER_ID, null);
        assertThrows(InvalidRequestException.class, () -> service.cancel(actor, MEMBER_ID, null)); // already cancelled

        Member ended = existingMember(memberWithoutMembership("Ana"));
        ended.setMembership(new Membership(premium, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30)));
        Long endedActor = loggedInAs(ended);
        assertThrows(InvalidRequestException.class, () -> service.cancel(endedActor, MEMBER_ID, null));

        Member dropIn = existingMember(memberWithoutMembership("Dan"));
        dropIn.setMembership(new Membership(new com.boxmanager.model.DropIn("Drop-In", new BigDecimal("15.00")),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        Long dropActor = loggedInAs(dropIn);
        assertThrows(InvalidRequestException.class, () -> service.cancel(dropActor, MEMBER_ID, null));

        existingMember(member("Luis", premium));
        Long other = loggedInAs(memberWithoutMembership("Zed"));
        assertThrows(UnauthorizedActionException.class, () -> service.cancel(other, MEMBER_ID, null));
    }

    @Test
    void cancel_byFinance_throwsUnauthorized() {
        Long finance = actingAs(users, Role.FINANCE);

        assertThrows(UnauthorizedActionException.class, () -> service.cancel(finance, MEMBER_ID, null));
    }

    @Test
    void resume_takesTheCancellationBack_butOnlyIfThereIsOne() {
        Member client = existingMember(member("Eva", premium));
        Long actor = loggedInAs(client);
        assertThrows(InvalidRequestException.class, () -> service.resume(actor, MEMBER_ID)); // nothing cancelled

        service.cancel(actor, MEMBER_ID, "Other");
        Membership resumed = service.resume(actor, MEMBER_ID);

        assertThat(resumed.isCancelled()).isFalse();
        assertThat(resumed.isAutoRenew()).isTrue();
        verify(audit).record(anyString(), eq("MEMBERSHIP_RESUMED"), anyString(), anyString(), anyString());
    }
}
