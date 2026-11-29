package com.boxmanager.config;

import com.boxmanager.exception.OverdueBalanceException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.CancellationResult;
import com.boxmanager.service.InvoiceService;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Checks the sample data required by the spec, then runs the demo scenarios on it through the
 * real services. The last test changes data, so the order is fixed.
 */
@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DataLoaderIntegrationTest {

    @Autowired private AppUserRepository users;
    @Autowired private CoachRepository coaches;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private MemberRepository members;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private BookingRepository bookings;
    @Autowired private InvoiceService invoiceService;
    @Autowired private BookingService bookingService;
    @Autowired private PasswordEncoder passwordEncoder;

    private Member member(String code) {
        return members.findByMemberCode(code).orElseThrow();
    }

    private Long userId(String username) {
        return users.findByUsername(username).orElseThrow().getId();
    }

    private ClassSession tomorrowFullSession() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        return sessions.findByStartBetweenOrderByStartAsc(tomorrow.atStartOfDay(), tomorrow.plusDays(1).atStartOfDay())
                .stream().filter(ClassSession::isFull).findFirst().orElseThrow();
    }

    @Test
    @Order(1)
    void loadsOneUserPerRoleWithBcryptPasswords() {
        Map<String, Role> expected = Map.of("reception", Role.RECEPTIONIST, "hyroxcoach", Role.HYROX_COACH,
                "strengthcoach", Role.STRENGTH_COACH, "finance", Role.FINANCE, "admin", Role.SYS_ADMIN);

        expected.forEach((username, role) -> {
            AppUser user = users.findByUsername(username).orElseThrow();
            assertThat(user.getRole()).isEqualTo(role);
            assertThat(user.getPasswordHash()).startsWith("$2").isNotEqualTo(username + "123");
            assertThat(passwordEncoder.matches(username + "123", user.getPasswordHash())).isTrue();
        });
    }

    @Test
    @Order(2)
    void loadsCoachesPlansAndFourMembersWithOneOverdue() {
        assertThat(coaches.findAll()).extracting(Coach::getFullName).contains("Ana Ruiz", "Marco Lee");
        assertThat(plans.findAll()).extracting(MembershipPlan::getName)
                .contains("Unlimited", "10-Class Pack", "Drop-In");
        assertThat(List.of("MEM-0001", "MEM-0002", "MEM-0003", "MEM-0004"))
                .allSatisfy(code -> assertThat(members.findByMemberCode(code)).isPresent());

        assertThat(invoiceService.hasOverdueInvoice(member("MEM-0003"))).isTrue();
        assertThat(invoiceService.hasOverdueInvoice(member("MEM-0001"))).isFalse();
        assertThat(invoiceService.hasOverdueInvoice(member("MEM-0004"))).isFalse();
    }

    @Test
    @Order(3)
    void loadsTodayWithLastSpotAndTomorrowFullWithWaitlist() {
        LocalDate today = LocalDate.now();
        List<ClassSession> todays = sessions.findByStartBetweenOrderByStartAsc(today.atStartOfDay(),
                today.plusDays(1).atStartOfDay());
        assertThat(todays).anyMatch(s -> s.getSpotsLeft() == 1);

        ClassSession full = tomorrowFullSession();
        List<Booking> waitlist = bookings.findBySessionAndStatusOrderByWaitlistPositionAsc(full, BookingStatus.WAITLISTED);
        assertThat(waitlist).extracting(b -> b.getMember().getMemberCode()).containsExactly("MEM-0003", "MEM-0004");
    }

    @Test
    @Order(4)
    void loadsCompletedSessionsWithConfirmedAttendance() {
        LocalDate today = LocalDate.now();
        List<ClassSession> past = sessions.findByStartBetweenOrderByStartAsc(today.minusDays(7).atStartOfDay(),
                today.atStartOfDay());

        assertThat(past).anyMatch(s -> s.getStatus() == SessionStatus.COMPLETED && s.isAttendanceConfirmed()
                && s.getAttendedCount() > 0);
        assertThat(past).anyMatch(s -> s.getStatus() == SessionStatus.COMPLETED && !s.isAttendanceConfirmed());
        assertThat(past).anyMatch(s -> s.getStatus() == SessionStatus.CANCELLED);
    }

    @Test
    @Order(5)
    void bookingMemberWithOverdueInvoice_isBlocked() {
        // Arrange: tomorrow's empty class, where Sofia (MEM-0003, overdue invoice) has no booking yet
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        ClassSession empty = sessions.findByStartBetweenOrderByStartAsc(tomorrow.atStartOfDay(),
                        tomorrow.plusDays(1).atStartOfDay())
                .stream().filter(s -> s.getBookedCount() == 0).findFirst().orElseThrow();

        // Act + Assert
        OverdueBalanceException error = assertThrows(OverdueBalanceException.class, () ->
                bookingService.bookClass(userId("reception"), member("MEM-0003").getId(), empty.getId()));
        assertThat(error.getMessage()).isEqualTo("Sofia Navarro has an overdue invoice");
    }

    @Test
    @Order(6)
    void cancellingInFullSession_skipsOverdueMemberAndPromotesNext() {
        // Arrange: Laura (MEM-0001) is booked in tomorrow's full class
        ClassSession full = tomorrowFullSession();
        Booking laurasBooking = bookings.findBySessionAndStatus(full, BookingStatus.BOOKED).stream()
                .filter(b -> b.getMember().getMemberCode().equals("MEM-0001")).findFirst().orElseThrow();

        // Act
        CancellationResult result = bookingService.cancelBooking(userId("reception"), laurasBooking.getId());

        // Assert: Sofia (overdue) is skipped, Pablo is promoted and moves from position 2 to booked
        assertThat(result.promoted()).isPresent();
        assertThat(result.promoted().get().getMember().getMemberCode()).isEqualTo("MEM-0004");
        List<Booking> waitlist = bookings.findBySessionAndStatusOrderByWaitlistPositionAsc(full, BookingStatus.WAITLISTED);
        assertThat(waitlist).extracting(b -> b.getMember().getMemberCode()).containsExactly("MEM-0003");
        assertThat(waitlist.get(0).getWaitlistPosition()).isEqualTo(1);
        assertThat(sessions.findById(full.getId()).orElseThrow().isFull()).isTrue();
    }
}
