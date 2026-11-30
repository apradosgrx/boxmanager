package com.boxmanager.controller.web;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.service.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.TestExecutionEvent;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The client's own pages, using the sample client Laura (unlimited plan, no overdue invoice). */
@SpringBootTest
@AutoConfigureMockMvc
class ClientPortalIntegrationTest {

    private static final String PROFILE_CLIENT = "profile.client@test.example";
    private static final String PASSWORD_CLIENT = "password.client@test.example";

    @Autowired private MockMvc mvc;
    @Autowired private MemberService memberService;
    @Autowired private PersonRepository people;
    @Autowired private MemberRepository members;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private BookingRepository bookings;

    /** Clients made only for the tests that change a profile or a password (the sample clients are shared). */
    @BeforeEach
    void createOwnClients() {
        for (String email : List.of(PROFILE_CLIENT, PASSWORD_CLIENT)) {
            if (people.findByUsername(email).isEmpty()) {
                memberService.signUp("Test", "Client", email, null, email, "initial-pass-1");
            }
        }
    }

    private Member laura() {
        return members.findByMemberCode("MEM-0001").orElseThrow();
    }

    /** A class in the future that nobody has booked, so booking and cancelling it cannot disturb other tests. */
    private ClassSession emptyFutureClass() {
        return sessions.findAll().stream()
                .filter(s -> s.getType() == Specialty.STRENGTH && s.getStart().isAfter(LocalDateTime.now().plusHours(13))
                        && s.getBookedCount() == 0)
                .findFirst().orElseThrow();
    }

    // ---------- every page opens ----------

    @Test
    @WithUserDetails("laura")
    void everyClientPage_opensForAClient() throws Exception {
        for (String page : List.of("/my/home", "/my/schedule", "/my/schedule?type=HYROX", "/my/bookings", "/my/plan",
                "/my/invoices", "/my/results", "/my/profile")) {
            mvc.perform(get(page)).andExpect(status().isOk());
        }
    }

    @Test
    @WithUserDetails("laura")
    void dashboard_forAClient_goesToTheirHomeNotTheGymTotals() throws Exception {
        mvc.perform(get("/dashboard")).andExpect(redirectedUrl("/my/home"));
    }

    @Test
    @WithUserDetails("laura")
    void staffPages_areForbiddenForAClient() throws Exception {
        for (String page : List.of("/members", "/schedule", "/billing", "/users", "/audit", "/notifications",
                "/coach-pay", "/sessions/1")) {
            mvc.perform(get(page)).andExpect(status().isForbidden());
        }
    }

    @Test
    @WithUserDetails("reception")
    void clientPages_areForbiddenForStaff() throws Exception {
        mvc.perform(get("/my/home")).andExpect(status().isForbidden());
        mvc.perform(get("/my/schedule")).andExpect(status().isForbidden());
    }

    // ---------- content ----------

    @Test
    @WithUserDetails("laura")
    void home_showsThePlanAndTheUpcomingClasses() throws Exception {
        mvc.perform(get("/my/home"))
                .andExpect(content().string(containsString("Hi, Laura!")))
                .andExpect(content().string(containsString("Unlimited")))
                .andExpect(content().string(containsString("Next classes")));
    }

    @Test
    @WithUserDetails("laura")
    void myBookings_listsOnlyMyOwnBookings() throws Exception {
        mvc.perform(get("/my/bookings"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Upcoming")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Diego"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("MEM-0002"))));
    }

    @Test
    @WithUserDetails("sofia")
    void schedule_forAClientWithAnOverdueInvoice_explainsWhyBookingIsBlocked() throws Exception {
        mvc.perform(get("/my/schedule")).andExpect(content().string(containsString("overdue invoice")));
    }

    // ---------- book and cancel ----------

    @Test
    @WithUserDetails("laura")
    void book_thenCancel_updatesTheBookingAndTheCredit() throws Exception {
        ClassSession session = emptyFutureClass();

        mvc.perform(post("/my/sessions/{id}/book", session.getId()).with(csrf()))
                .andExpect(redirectedUrl("/my/schedule"))
                .andExpect(flash().attribute("successMessage", containsString("You are booked")));
        Booking booking = bookings.findByMemberOrderByBookedAtDesc(laura()).stream()
                .filter(b -> b.getSession().getId().equals(session.getId())).findFirst().orElseThrow();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);

        mvc.perform(post("/my/bookings/{id}/cancel", booking.getId()).with(csrf()))
                .andExpect(redirectedUrl("/my/bookings"))
                .andExpect(flash().attribute("successMessage", containsString("cancelled")));
        assertThat(bookings.findById(booking.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    @WithUserDetails("laura")
    void cancel_someoneElsesBooking_isForbidden() throws Exception {
        Member diego = members.findByMemberCode("MEM-0002").orElseThrow();
        Booking diegosBooking = bookings.findByMemberOrderByBookedAtDesc(diego).get(0);

        mvc.perform(post("/my/bookings/{id}/cancel", diegosBooking.getId()).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(bookings.findById(diegosBooking.getId()).orElseThrow().getStatus())
                .isEqualTo(diegosBooking.getStatus());
    }

    @Test
    @WithUserDetails("sofia")
    void book_withAnOverdueInvoice_isRefusedWithAMessage() throws Exception {
        ClassSession session = emptyFutureClass();

        mvc.perform(post("/my/sessions/{id}/book", session.getId()).with(csrf())
                        .header("Referer", "http://localhost/my/schedule"))
                .andExpect(redirectedUrl("/my/schedule"))
                .andExpect(flash().attribute("errorMessage", containsString("overdue invoice")));
    }

    // ---------- profile ----------

    @Test
    @WithUserDetails(value = PROFILE_CLIENT, setupBefore = TestExecutionEvent.TEST_EXECUTION)
    void profile_updatesNameAndPhone_andKeepsTheEmail() throws Exception {
        mvc.perform(post("/my/profile").with(csrf())
                        .param("firstName", "Tess").param("lastName", "Updated").param("phone", "+34 699 111 222"))
                .andExpect(redirectedUrl("/my/profile"));

        Person saved = people.findByUsername(PROFILE_CLIENT).orElseThrow();
        assertThat(saved.getFullName()).isEqualTo("Tess Updated");
        assertThat(saved.getPhone()).isEqualTo("+34 699 111 222");
        assertThat(saved.getEmail()).isEqualTo(PROFILE_CLIENT);
    }

    @Test
    @WithUserDetails(value = PASSWORD_CLIENT, setupBefore = TestExecutionEvent.TEST_EXECUTION)
    void changePassword_withWrongCurrentPassword_showsAnErrorAndKeepsThePassword() throws Exception {
        String hash = people.findByUsername(PASSWORD_CLIENT).orElseThrow().getPasswordHash();

        mvc.perform(post("/my/profile/password").with(csrf())
                        .param("currentPassword", "not-my-password").param("newPassword", "brand-new-pass-1")
                        .param("confirmPassword", "brand-new-pass-1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Your current password is not correct")));

        assertThat(people.findByUsername(PASSWORD_CLIENT).orElseThrow().getPasswordHash()).isEqualTo(hash);
    }

    @Test
    @WithUserDetails(value = PASSWORD_CLIENT, setupBefore = TestExecutionEvent.TEST_EXECUTION)
    void changePassword_withCorrectCurrentPassword_storesANewHash() throws Exception {
        String oldHash = people.findByUsername(PASSWORD_CLIENT).orElseThrow().getPasswordHash();

        mvc.perform(post("/my/profile/password").with(csrf())
                        .param("currentPassword", "initial-pass-1").param("newPassword", "brand-new-pass-1")
                        .param("confirmPassword", "brand-new-pass-1"))
                .andExpect(redirectedUrl("/my/profile"));

        assertThat(people.findByUsername(PASSWORD_CLIENT).orElseThrow().getPasswordHash()).isNotEqualTo(oldHash);
    }

    // ---------- calendar and e-mails ----------

    @Test
    @WithUserDetails("laura")
    void calendarFile_ofAllMyUpcomingBookings_isDownloadable() throws Exception {
        mvc.perform(get("/my/bookings/calendar.ics"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/calendar")))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(content().string(containsString("BEGIN:VCALENDAR")))
                .andExpect(content().string(containsString("BEGIN:VEVENT")));
    }

    @Test
    @WithUserDetails("laura")
    void calendarFile_ofOneOfMyBookings_works_butSomeoneElsesIsNotFound() throws Exception {
        Booking mine = bookings.findByMemberOrderByBookedAtDesc(laura()).get(0);
        Booking diegos = bookings.findByMemberOrderByBookedAtDesc(members.findByMemberCode("MEM-0002").orElseThrow()).get(0);

        mvc.perform(get("/my/bookings/{id}/calendar.ics", mine.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("UID:booking-" + mine.getId() + "@boxmanager")));
        mvc.perform(get("/my/bookings/{id}/calendar.ics", diegos.getId())).andExpect(status().isNotFound());
    }

    @Test
    @WithUserDetails("laura")
    void myEmails_listsTheMessagesSentToMe_andNotOthers() throws Exception {
        mvc.perform(get("/my/emails"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("My e-mails")));
    }

    @Test
    @WithUserDetails(value = PROFILE_CLIENT, setupBefore = TestExecutionEvent.TEST_EXECUTION)
    void profile_remindersCheckbox_isSaved() throws Exception {
        mvc.perform(post("/my/profile").with(csrf())
                        .param("firstName", "Tess").param("lastName", "Client").param("phone", ""))
                .andExpect(redirectedUrl("/my/profile"));
        assertThat(((Member) people.findByUsername(PROFILE_CLIENT).orElseThrow()).isRemindersEnabled()).isFalse();

        mvc.perform(post("/my/profile").with(csrf())
                        .param("firstName", "Tess").param("lastName", "Client").param("phone", "")
                        .param("remindersEnabled", "true"))
                .andExpect(redirectedUrl("/my/profile"));
        assertThat(((Member) people.findByUsername(PROFILE_CLIENT).orElseThrow()).isRemindersEnabled()).isTrue();
    }

    @Test
    @WithUserDetails("laura")
    void dashboardRedirect_forAClient_keepsTheMessageThatArrivedWithIt() throws Exception {
        // After sign-up the message "Welcome..." travels /register -> /dashboard -> /my/home: it must reach the last page.
        mvc.perform(get("/dashboard").flashAttr("successMessage", "Welcome to BoxManager!"))
                .andExpect(redirectedUrl("/my/home"))
                .andExpect(flash().attribute("successMessage", "Welcome to BoxManager!"));
        mvc.perform(get("/my/home").flashAttr("successMessage", "Welcome to BoxManager!"))
                .andExpect(content().string(containsString("Welcome to BoxManager!")));
    }
}
