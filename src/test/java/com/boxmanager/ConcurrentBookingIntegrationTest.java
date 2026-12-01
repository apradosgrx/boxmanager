package com.boxmanager;

import com.boxmanager.model.Person;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.MonthlyUnlimited;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two members try to book the LAST spot at the same moment, on the real database.
 * Only one may end up BOOKED; the other must be WAITLISTED (optimistic lock + retry + waitlist).
 * Repeated for several sessions to give the race many chances to happen.
 */
@SpringBootTest
class ConcurrentBookingIntegrationTest {

    private static final int ROUNDS = 10;

    @Autowired private BookingService bookingService;
    @Autowired private PersonRepository users;
    @Autowired private CoachRepository coaches;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private MemberRepository members;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private BookingRepository bookings;

    @Test
    void twoConcurrentBookingsForLastSpot_onlyOneIsBooked() throws Exception {
        // Arrange (shared)
        Person receptionist = users.save(TestPeople.of(Role.RECEPTIONIST, "race-reception"));
        Coach coach = coaches.save(new Coach("Race", "Coach", "race.coach@boxmanager.test", null, Specialty.HYROX));
        MembershipPlan plan = plans.save(new MonthlyUnlimited("Race Unlimited", new BigDecimal("90.00")));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 1; round <= ROUNDS; round++) {
                // Arrange: a session with capacity 1 and two members with credits
                ClassSession session = sessions.save(new ClassSession(Specialty.HYROX, coach, "Race Room " + round,
                        LocalDateTime.now().plusDays(3).plusHours(round), 60, 1));
                Member first = member(plan, 9000 + round * 2);
                Member second = member(plan, 9001 + round * 2);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch go = new CountDownLatch(1);

                // Act: both threads wait at the gate, then book at the same time
                Future<Booking> a = pool.submit(bookAtSignal(ready, go, receptionist, first, session));
                Future<Booking> b = pool.submit(bookAtSignal(ready, go, receptionist, second, session));
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                go.countDown();
                List<BookingStatus> statuses = List.of(
                        a.get(30, TimeUnit.SECONDS).getStatus(), b.get(30, TimeUnit.SECONDS).getStatus());

                // Assert: exactly one BOOKED, one WAITLISTED, and the session row agrees
                assertThat(statuses).as("round %d", round)
                        .containsExactlyInAnyOrder(BookingStatus.BOOKED, BookingStatus.WAITLISTED);
                assertThat(bookings.countBySessionAndStatus(session, BookingStatus.BOOKED)).isEqualTo(1);
                assertThat(sessions.findById(session.getId()).orElseThrow().getBookedCount()).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<Booking> bookAtSignal(CountDownLatch ready, CountDownLatch go, Person actor,
                                           Member member, ClassSession session) {
        return () -> {
            ready.countDown();
            go.await();
            return bookingService.bookClass(actor.getId(), member.getId(), session.getId());
        };
    }

    private Member member(MembershipPlan plan, int code) {
        Member member = new Member("Racer", String.valueOf(code), "racer" + code + "@boxmanager.test", null);
        member.assignMemberCode(code);
        member.setMembership(new Membership(plan, LocalDate.now().minusDays(1), LocalDate.now().plusDays(29)));
        member.signWaiver(java.time.LocalDateTime.now(), "paper", true);
        return members.save(member);
    }
}
