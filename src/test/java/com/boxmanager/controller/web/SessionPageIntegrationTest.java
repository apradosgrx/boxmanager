package com.boxmanager.controller.web;

import com.boxmanager.dto.BookingRequest;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.MembershipService;
import com.boxmanager.service.ScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Session detail page: capacity, booked list, waitlist, booking/cancel (receptionist) and
 * attendance (coach), rendered with the real templates, services and sample data.
 * Each test that changes data creates its own session on its own day, so tests do not interfere.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SessionPageIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private PersonRepository users;
    @Autowired private MemberRepository members;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private CoachRepository coaches;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private BookingRepository bookings;
    @Autowired private MemberService memberService;
    @Autowired private MembershipService membershipService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private BookingService bookingService;

    // ---------- helpers ----------

    private Long receptionId() {
        return users.findByUsername("reception").orElseThrow().getId();
    }

    private Long coachId(Specialty specialty) {
        return coaches.findAll().stream().filter(c -> c.getSpecialty() == specialty).map(Coach::getId)
                .findFirst().orElseThrow();
    }

    /** A new member with an Unlimited plan, so they can book. */
    private Member memberWithPlan(String firstName) {
        Member member = memberService.register(receptionId(), firstName, "Session",
                firstName.toLowerCase() + "@session.test", null);
        Long unlimited = plans.findAll().stream().filter(p -> p.getName().equals("Unlimited"))
                .map(MembershipPlan::getId).findFirst().orElseThrow();
        membershipService.sellPlan(receptionId(), member.getId(), unlimited, LocalDate.now());
        memberService.recordPaperWaiver(receptionId(), member.getId()); // a client must have signed the waiver to book
        return member;
    }

    /** A session far enough ahead that cancelling is never "late", and inside a one-month plan; one day per test avoids clashes. */
    private ClassSession newSession(Specialty type, int daysAhead, int capacity) {
        return scheduleService.createSession(receptionId(), type, coachId(type), "Room T" + daysAhead,
                LocalDate.now().plusDays(daysAhead).atTime(10, 0), 60, capacity);
    }

    private Booking book(Member member, ClassSession session) {
        return bookingService.bookClass(receptionId(), member.getId(), session.getId());
    }

    private Member sampleMember(String code) {
        return members.findAll().stream().filter(m -> m.getMemberCode().equals(code)).findFirst().orElseThrow();
    }

    /** Sample data: tomorrow 07:00, full HYROX class, waitlist [Sofia (overdue), Pablo]. */
    private ClassSession sampleFullClass() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        return sessions.findByStartBetweenOrderByStartAsc(tomorrow.atStartOfDay(), tomorrow.plusDays(1).atStartOfDay())
                .stream().filter(s -> s.getType() == Specialty.HYROX).findFirst().orElseThrow();
    }

    // ---------- viewing ----------

    @Test
    @WithUserDetails("reception")
    void detail_asReceptionist_showsCapacityWaitlistAndBookForm() throws Exception {
        ClassSession full = sampleFullClass();

        mvc.perform(get("/sessions/{id}", full.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(full.getBookedCount() + "/" + full.getCapacity())))
                .andExpect(content().string(containsString("Sofia Navarro")))
                .andExpect(content().string(containsString("#1")))
                .andExpect(content().string(containsString("Book a member")))
                .andExpect(content().string(containsString("Add to waitlist")))
                .andExpect(content().string(not(containsString("Confirm attendance"))));
    }

    @Test
    @WithUserDetails("strengthcoach")
    void detail_asCoachOfOtherSpecialty_isReadOnly() throws Exception {
        ClassSession full = sampleFullClass();

        mvc.perform(get("/sessions/{id}", full.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Only the HYROX coach can record attendance")))
                .andExpect(content().string(not(containsString("Book a member"))))
                .andExpect(content().string(not(containsString(">Attended</button>"))))
                .andExpect(content().string(not(containsString(">Cancel</button>"))));
    }

    @Test
    @WithUserDetails("finance")
    void detail_asFinance_isForbidden() throws Exception {
        mvc.perform(get("/sessions/{id}", sampleFullClass().getId()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("reception")
    void detail_unknownSession_shows404Page() throws Exception {
        mvc.perform(get("/sessions/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Session not found")));
    }

    // ---------- booking (receptionist) ----------

    @Test
    @WithUserDetails("reception")
    void bookLastSpot_thenNextMemberIsWaitlisted() throws Exception {
        ClassSession session = newSession(Specialty.STRENGTH, 14, 1);
        Member first = memberWithPlan("Lastspot");
        Member second = memberWithPlan("Waiter");

        mvc.perform(post("/sessions/{id}/book", session.getId()).with(csrf())
                        .param("memberId", first.getId().toString()).param("sessionId", session.getId().toString()))
                .andExpect(redirectedUrl("/sessions/" + session.getId()))
                .andExpect(flash().attribute("successMessage", containsString("is booked (1/1): the class is now full")));

        mvc.perform(post("/sessions/{id}/book", session.getId()).with(csrf())
                        .param("memberId", second.getId().toString()).param("sessionId", session.getId().toString()))
                .andExpect(redirectedUrl("/sessions/" + session.getId()))
                .andExpect(flash().attribute("warningMessage",
                        containsString("Session is full: Waiter Session was added to the waitlist (position 1)")));

        mvc.perform(get("/sessions/{id}", session.getId()))
                .andExpect(content().string(containsString("1/1")))
                .andExpect(content().string(containsString("Waiter Session")));
    }

    @Test
    @WithUserDetails("reception")
    void bookMemberWithOverdueInvoice_returnsWithRedAlertAndKeepsSelection() throws Exception {
        ClassSession session = newSession(Specialty.HYROX, 15, 5);
        Member sofia = sampleMember("MEM-0003");

        mvc.perform(post("/sessions/{id}/book", session.getId()).with(csrf())
                        .header("Referer", "http://localhost/sessions/" + session.getId())
                        .param("memberId", sofia.getId().toString()).param("sessionId", session.getId().toString()))
                .andExpect(redirectedUrl("/sessions/" + session.getId()))
                .andExpect(flash().attribute("errorMessage", "Sofia Navarro has an overdue invoice"))
                .andExpect(result -> assertThat(result.getFlashMap().get("form"))
                        .isInstanceOfSatisfying(BookingRequest.class,
                                form -> assertThat(form.memberId()).isEqualTo(sofia.getId())));
        assertThat(bookings.findBySession(session)).isEmpty();
    }

    @Test
    @WithUserDetails("reception")
    void book_withoutChoosingMember_showsError() throws Exception {
        ClassSession session = newSession(Specialty.HYROX, 16, 5);

        mvc.perform(post("/sessions/{id}/book", session.getId()).with(csrf())
                        .param("memberId", "").param("sessionId", session.getId().toString()))
                .andExpect(redirectedUrl("/sessions/" + session.getId()))
                .andExpect(flash().attribute("errorMessage", "Choose the member to book."));
    }

    @Test
    @WithUserDetails("reception")
    void cancelBooking_promotesFirstEligibleAndSkipsOverdueMember() throws Exception {
        // Sample class: full, waitlist [Sofia (overdue) #1, Pablo #2]
        ClassSession full = sampleFullClass();
        Booking booked = bookings.findBySessionAndStatus(full, BookingStatus.BOOKED).get(0);

        mvc.perform(post("/sessions/{s}/bookings/{b}/cancel", full.getId(), booked.getId()).with(csrf()))
                .andExpect(redirectedUrl("/sessions/" + full.getId()))
                .andExpect(flash().attribute("successMessage",
                        containsString("Pablo Ortega was promoted from the waitlist and notified")));

        List<Booking> waitlist = bookings.findBySessionAndStatus(full, BookingStatus.WAITLISTED);
        assertThat(waitlist).extracting(b -> b.getMember().getFirstName()).containsExactly("Sofia");
        assertThat(waitlist.get(0).getWaitlistPosition()).isEqualTo(1);
    }

    @Test
    @WithUserDetails("reception")
    void cancelBooking_whenOnlyIneligibleMembersWait_saysNobodyCouldTakeTheSpot() throws Exception {
        ClassSession session = newSession(Specialty.HYROX, 17, 1);
        Member booked = memberWithPlan("Leaver");
        Booking booking = book(booked, session);
        Member blocked = memberWithPlan("Blocked");
        book(blocked, session); // waitlisted
        membershipService.freeze(receptionId(), blocked.getId());

        mvc.perform(post("/sessions/{s}/bookings/{b}/cancel", session.getId(), booking.getId()).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("Nobody on the waitlist could take the free spot")));
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void cancelBooking_asCoach_isRejectedWith403Page() throws Exception {
        ClassSession full = sampleFullClass();
        Booking anyBooking = bookings.findBySession(full).get(0);

        mvc.perform(post("/sessions/{s}/bookings/{b}/cancel", full.getId(), anyBooking.getId()).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Access denied")));
    }

    // ---------- attendance (coach) ----------

    @Test
    @WithUserDetails("strengthcoach")
    void coach_marksAttendedAndNoShow_thenConfirmsAttendance() throws Exception {
        ClassSession session = newSession(Specialty.STRENGTH, 18, 5);
        Booking came = book(memberWithPlan("Came"), session);
        Booking missed = book(memberWithPlan("Missed"), session);
        Booking forgot = book(memberWithPlan("Forgot"), session);

        mvc.perform(get("/sessions/{id}", session.getId()))
                .andExpect(content().string(containsString(">Attended</button>")))
                .andExpect(content().string(containsString(">No-show</button>")))
                .andExpect(content().string(containsString("Confirm attendance")))
                .andExpect(content().string(not(containsString("Book a member"))));

        mvc.perform(post("/sessions/{s}/bookings/{b}/attend", session.getId(), came.getId()).with(csrf()))
                .andExpect(flash().attribute("successMessage", "Came Session marked as attended."));
        mvc.perform(post("/sessions/{s}/bookings/{b}/no-show", session.getId(), missed.getId()).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("no-show: the credit is kept and a €5.00 fee")));
        mvc.perform(post("/sessions/{id}/confirm-attendance", session.getId()).with(csrf()))
                .andExpect(redirectedUrl("/sessions/" + session.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Attendance confirmed: 1 attended")));

        ClassSession saved = sessions.findById(session.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(SessionStatus.COMPLETED);
        assertThat(saved.isAttendanceConfirmed()).isTrue();
        assertThat(bookings.findById(forgot.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.NO_SHOW);

        mvc.perform(get("/sessions/{id}", session.getId()))
                .andExpect(content().string(containsString("Attendance confirmed")))
                .andExpect(content().string(not(containsString(">Attended</button>"))));
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void markAttended_byCoachOfOtherSpecialty_isRejectedWith403Page() throws Exception {
        ClassSession strength = newSession(Specialty.STRENGTH, 19, 5);
        Booking booking = book(memberWithPlan("Wrongcoach"), strength);

        mvc.perform(post("/sessions/{s}/bookings/{b}/attend", strength.getId(), booking.getId()).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(bookings.findById(booking.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    @WithUserDetails("strengthcoach")
    void confirmAttendanceTwice_returnsWithRedAlert() throws Exception {
        ClassSession session = newSession(Specialty.STRENGTH, 20, 5);
        mvc.perform(post("/sessions/{id}/confirm-attendance", session.getId()).with(csrf()));

        mvc.perform(post("/sessions/{id}/confirm-attendance", session.getId()).with(csrf())
                        .header("Referer", "http://localhost/sessions/" + session.getId()))
                .andExpect(redirectedUrl("/sessions/" + session.getId()))
                .andExpect(flash().attribute("errorMessage", containsString("already confirmed")));
    }
}
