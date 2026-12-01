package com.boxmanager.service;

import com.boxmanager.model.ClassPack;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.MonthlyUnlimited;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.TestPeople;
import com.boxmanager.repository.PersonRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.mockito.Mockito.when;

/** Shared test data. "Now" is frozen at 2026-06-15 08:00 so time-based rules are predictable. */
final class Fixtures {

    static final ZoneId ZONE = ZoneId.of("UTC");
    static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 15, 8, 0);
    static final LocalDate TODAY = NOW.toLocalDate();
    static final Long ACTOR_ID = 100L;

    private Fixtures() {
    }

    static Clock clock() {
        return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }

    /** Makes the mocked user repository return a user with the given role for {@link #ACTOR_ID}. */
    static Long actingAs(PersonRepository users, Role role) {
        when(users.findById(ACTOR_ID)).thenReturn(Optional.of(user(role)));
        return ACTOR_ID;
    }

    static Person user(Role role) {
        return TestPeople.of(role, role.name().toLowerCase());
    }

    static MembershipPlan unlimited() {
        return new MonthlyUnlimited("Unlimited", new BigDecimal("90.00"));
    }

    static MembershipPlan classPack(int credits) {
        return new ClassPack(credits + " pack", new BigDecimal("80.00"), credits);
    }

    /** A member whose membership runs June 1 – June 30 (15 days left "today"). */
    static Member member(String firstName, MembershipPlan plan) {
        Member member = new Member(firstName, "Test", firstName.toLowerCase() + "@boxmanager.test", null);
        member.setMembership(new Membership(plan, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        member.signWaiver(NOW, "paper", true);
        return member;
    }

    static Member memberWithoutMembership(String firstName) {
        Member member = new Member(firstName, "Test", firstName.toLowerCase() + "@boxmanager.test", null);
        member.signWaiver(NOW, "paper", true);
        return member;
    }

    /** A client who never accepted the waiver. */
    static Member memberWithoutWaiver(String firstName, MembershipPlan plan) {
        Member member = new Member(firstName, "Test", firstName.toLowerCase() + "@boxmanager.test", null);
        member.setMembership(new Membership(plan, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));
        return member;
    }

    static Coach coach(Specialty specialty) {
        return new Coach("Coach", specialty.name(), specialty.name().toLowerCase() + "@boxmanager.test", null, specialty);
    }

    static ClassSession session(Coach coach, LocalDateTime start, int capacity) {
        return new ClassSession(coach.getSpecialty(), coach, "Room A", start, 60, capacity);
    }

    /** A completed session with confirmed attendance. */
    static ClassSession completedSession(Coach coach, int attendees) {
        ClassSession session = session(coach, NOW.minusDays(1), Math.max(attendees, 1));
        for (int i = 0; i < attendees; i++) {
            session.reserveSpot();
        }
        session.markCompleted();
        session.confirmAttendance(attendees);
        return session;
    }
}
