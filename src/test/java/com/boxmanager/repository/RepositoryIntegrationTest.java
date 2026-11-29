package com.boxmanager.repository;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.MonthlyUnlimited;
import com.boxmanager.model.Membership;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class RepositoryIntegrationTest {

    @Autowired private MemberRepository members;
    @Autowired private CoachRepository coaches;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private BookingRepository bookings;

    private Member savedMember(String first, String last, int sequence) {
        Member member = new Member(first, last, first.toLowerCase() + "@boxmanager.test", null);
        member.assignMemberCode(sequence);
        return members.save(member);
    }

    @Test
    void memberRepository_findsByCodeAndSearchesNameIgnoringCase() {
        savedMember("Luis", "Diaz", 1);
        savedMember("Eva", "Park", 2);

        assertThat(members.findByMemberCode("MEM-0002")).isPresent()
                .get().extracting(Member::getFullName).isEqualTo("Eva Park");
        assertThat(members.findByFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCaseOrMemberCodeContainingIgnoreCase(
                "DIA", "DIA", "DIA")).hasSize(1);
    }

    @Test
    void membership_persistsWithItsPlanThroughMember() {
        Member member = savedMember("Luis", "Diaz", 3);
        MonthlyUnlimited plan = plans.save(new MonthlyUnlimited("Unlimited", new BigDecimal("90.00")));
        member.setMembership(new Membership(plan, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));

        members.flush();
        Member reloaded = members.findById(member.getId()).orElseThrow();

        assertThat(reloaded.getMembership().getPlan().getName()).isEqualTo("Unlimited");
    }

    @Test
    void sessionRepository_findsConflictCandidatesByCoachOrRoom() {
        Coach coach = coaches.save(new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX));
        LocalDateTime start = LocalDateTime.of(2026, 6, 15, 9, 0);
        sessions.save(new ClassSession(Specialty.HYROX, coach, "Room A", start, 60, 10));
        sessions.save(new ClassSession(Specialty.HYROX, coach, "Room C", start.plusHours(5), 60, 10));

        List<ClassSession> found = sessions.findConflictCandidates(coach, "Room B",
                SessionStatus.SCHEDULED, start.minusDays(1), start.plusDays(1));

        assertThat(found).hasSize(2);
    }

    @Test
    void bookingRepository_returnsWaitlistInPositionOrder() {
        Coach coach = coaches.save(new Coach("Mo", "Lee", "mo@boxmanager.test", null, Specialty.STRENGTH));
        ClassSession session = sessions.save(new ClassSession(Specialty.STRENGTH, coach, "Room B",
                LocalDateTime.of(2026, 6, 15, 18, 0), 60, 1));
        LocalDateTime now = LocalDateTime.of(2026, 6, 14, 8, 0);
        Member second = savedMember("Bea", "Cruz", 4);
        Member first = savedMember("Ari", "Gil", 5);
        bookings.save(Booking.waitlisted(second, session, 2, now));
        bookings.save(Booking.waitlisted(first, session, 1, now));

        List<Booking> waitlist = bookings.findBySessionAndStatusOrderByWaitlistPositionAsc(
                session, BookingStatus.WAITLISTED);

        assertThat(waitlist).extracting(b -> b.getMember().getFullName())
                .containsExactly("Ari Gil", "Bea Cruz");
    }
}
