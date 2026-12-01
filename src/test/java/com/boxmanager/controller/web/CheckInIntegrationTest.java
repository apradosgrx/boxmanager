package com.boxmanager.controller.web;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.MembershipService;
import com.boxmanager.service.ScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The front desk's check-in page. The test makes its own class of "today", so it does not depend on the hour. */
@SpringBootTest
@AutoConfigureMockMvc
class CheckInIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ScheduleService scheduleService;
    @Autowired private BookingService bookingService;
    @Autowired private MembershipService membershipService;
    @Autowired private CoachRepository coaches;
    @Autowired private MemberRepository members;
    @Autowired private BookingRepository bookings;
    @Autowired private PersonRepository people;

    private Long receptionId() {
        return people.findByUsername("reception").orElseThrow().getId();
    }

    /** A class that started a minute ago today (so it is open for check-in at any hour), and Laura booked in it. */
    private Booking lauraBookedToday(String room) {
        // a coach of its own, so the classes of different tests never clash
        Coach coach = coaches.save(new Coach("Check", "Coach " + room, "checkin.coach@boxmanager.test", null, Specialty.HYROX));
        LocalDateTime start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(1);
        ClassSession session = scheduleService.createSession(receptionId(), Specialty.HYROX, coach.getId(), room, start, 60, 10);
        Member laura = members.findByMemberCode("MEM-0001").orElseThrow();
        return bookingService.bookClass(receptionId(), laura.getId(), session.getId());
    }

    @Test
    @WithUserDetails("reception")
    void checkInPage_listsTodaysClassesWithTheirClients_andCheckingInMarksThemArrived() throws Exception {
        Booking booking = lauraBookedToday("Check-in Room 1");

        mvc.perform(get("/checkin"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Laura Gomez")))
                .andExpect(content().string(containsString("Check in")));

        mvc.perform(post("/checkin/bookings/{id}", booking.getId()).with(csrf()))
                .andExpect(redirectedUrl("/checkin"))
                .andExpect(flash().attribute("successMessage", containsString("Laura Gomez is checked in")));

        assertThat(bookings.findById(booking.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.ATTENDED);
        mvc.perform(get("/checkin")).andExpect(content().string(containsString("Arrived")));
    }

    @Test
    @WithUserDetails("reception")
    void checkInPage_warnsAboutAFrozenPlan() throws Exception {
        Booking booking = lauraBookedToday("Check-in Room 2");
        Long lauraId = booking.getMember().getId();
        membershipService.freeze(receptionId(), lauraId);
        try {
            mvc.perform(get("/checkin")).andExpect(content().string(containsString("Plan is frozen")));
        } finally {
            membershipService.unfreeze(receptionId(), lauraId);
        }
    }

    @Test
    @WithUserDetails("reception")
    void checkingInTwice_showsAnError() throws Exception {
        Booking booking = lauraBookedToday("Check-in Room 3");
        mvc.perform(post("/checkin/bookings/{id}", booking.getId()).with(csrf())).andExpect(redirectedUrl("/checkin"));

        mvc.perform(post("/checkin/bookings/{id}", booking.getId()).with(csrf()).header("Referer", "http://localhost/checkin"))
                .andExpect(redirectedUrl("/checkin"))
                .andExpect(flash().attribute("errorMessage", containsString("Only booked members can be checked in")));
    }

    @Test
    @WithUserDetails("laura")
    void checkIn_isForbiddenForAClient() throws Exception {
        mvc.perform(get("/checkin")).andExpect(status().isForbidden());
        mvc.perform(post("/checkin/bookings/1").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void checkIn_isForbiddenForACoach() throws Exception {
        mvc.perform(get("/checkin")).andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("reception")
    void checkInMenuLink_isShownToTheReceptionist() throws Exception {
        mvc.perform(get("/dashboard")).andExpect(content().string(containsString("/checkin")));
    }
}
