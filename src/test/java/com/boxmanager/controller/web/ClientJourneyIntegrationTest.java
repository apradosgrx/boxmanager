package com.boxmanager.controller.web;

import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole path of a brand-new client, step by step in one session: sign up, see that booking is blocked,
 * buy a plan, pay the invoice, book a class, see it in "My bookings", cancel it.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ClientJourneyIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private MemberRepository members;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private InvoiceRepository invoices;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private BookingRepository bookings;

    @Test
    void newClient_signsUp_buysAPlan_pays_books_andCancels() throws Exception {
        // 1. sign up: logged in at once, session kept
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/register").with(csrf())
                        .param("firstName", "Journey").param("lastName", "Client").param("email", "journey.client@test.example")
                        .param("phone", "").param("password", "journey-pass-1").param("confirmPassword", "journey-pass-1")
                        .param("acceptWaiver", "true").param("acceptPrivacy", "true"))
                .andExpect(redirectedUrl("/dashboard"))
                .andReturn().getRequest().getSession(false);
        Member me = members.findAll().stream().filter(m -> m.getEmail().equals("journey.client@test.example"))
                .findFirst().orElseThrow();
        ClassSession target = sessions.findAll().stream()
                .filter(s -> s.getType() == Specialty.STRENGTH && s.getStart().isAfter(LocalDateTime.now().plusHours(13))
                        && s.getBookedCount() == 0).findFirst().orElseThrow();

        // 2. without a plan the booking is refused
        mvc.perform(post("/my/sessions/{id}/book", target.getId()).session(session).with(csrf())
                        .header("Referer", "http://localhost/my/schedule"))
                .andExpect(flash().attribute("errorMessage", containsString("no membership")));

        // 3. buys the unlimited plan: an invoice for 90 EUR appears
        MembershipPlan unlimited = plans.findAll().stream().filter(p -> p.getName().equals("Unlimited")).findFirst().orElseThrow();
        mvc.perform(post("/my/plan/{id}/buy", unlimited.getId()).session(session).with(csrf()))
                .andExpect(redirectedUrl("/my/invoices"))
                .andExpect(flash().attribute("successMessage", containsString("Your plan is Unlimited")));
        Invoice invoice = invoices.findByMemberOrderByIssueDateDesc(me).get(0);
        assertThat(invoice.outstanding()).isEqualByComparingTo("90.00");

        // 4. buying again while the plan is active is refused
        mvc.perform(post("/my/plan/{id}/buy", unlimited.getId()).session(session).with(csrf())
                        .header("Referer", "http://localhost/my/plan"))
                .andExpect(flash().attribute("errorMessage", containsString("already have an active plan")));

        // 5. pays the invoice (demo payment)
        mvc.perform(post("/my/invoices/{id}/pay", invoice.getId()).session(session).with(csrf()))
                .andExpect(redirectedUrl("/my/invoices"))
                .andExpect(flash().attribute("successMessage", containsString("Payment of")));
        assertThat(invoices.findById(invoice.getId()).orElseThrow().outstanding()).isEqualByComparingTo("0");

        // 6. books the class and sees it in "My bookings"
        mvc.perform(post("/my/sessions/{id}/book", target.getId()).session(session).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("You are booked")));
        mvc.perform(get("/my/bookings").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Booked")));

        // 7. cancels it (more than 12 h ahead): the booking is cancelled and the credit comes back
        var booking = bookings.findByMemberOrderByBookedAtDesc(members.findById(me.getId()).orElseThrow()).get(0);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        mvc.perform(post("/my/bookings/{id}/cancel", booking.getId()).session(session).with(csrf()))
                .andExpect(flash().attribute("successMessage", containsString("cancelled")));
        assertThat(bookings.findById(booking.getId()).orElseThrow().getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void planPage_forAClientWithAnActivePlan_hidesTheBuyButtons() throws Exception {
        mvc.perform(get("/my/plan").with(org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user(
                        com.boxmanager.config.BoxManagerUserDetails.from(members.findByMemberCode("MEM-0001").orElseThrow()))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("You can buy a new plan when this one ends")));
    }
}
