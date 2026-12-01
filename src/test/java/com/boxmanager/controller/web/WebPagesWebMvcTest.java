package com.boxmanager.controller.web;

import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.config.SecurityConfig;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Member;
import com.boxmanager.model.PayRuleType;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.CoachPayLine;
import com.boxmanager.service.CoachPayReport;
import com.boxmanager.service.CoachPayService;
import com.boxmanager.service.DashboardService;
import com.boxmanager.service.DashboardSummary;
import com.boxmanager.service.InvoiceService;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.PerformanceService;
import com.boxmanager.service.ScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Web layer only (@WebMvcTest): the real security rules, controllers and Thymeleaf templates, with the
 * services replaced by Mockito mocks. No database and no sample data are involved, so these tests show
 * that the login, the role rules and the pages work on their own.
 */
@WebMvcTest(controllers = {LoginController.class, DashboardWebController.class, MemberWebController.class,
        PerformanceWebController.class, CoachPayWebController.class})
@Import({SecurityConfig.class, Navigation.class, DurationFormat.class})
class WebPagesWebMvcTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 15, 8, 0);

    private static final BoxManagerUserDetails RECEPTION = principal(1L, "reception", "Rita Reyes", Role.RECEPTIONIST);
    private static final BoxManagerUserDetails HYROX_COACH = principal(2L, "hyroxcoach", "Ana Ruiz", Role.HYROX_COACH);
    private static final BoxManagerUserDetails FINANCE = principal(4L, "finance", "Fiona Fischer", Role.FINANCE);

    /** Beans the slice needs besides the controllers: a fixed clock and one login account. */
    @TestConfiguration
    static class TestBeans {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW.atZone(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            return new BCryptPasswordEncoder();
        }

        /** Only "reception" / "reception123" exists, stored as a BCrypt hash like the real users. */
        @Bean
        UserDetailsService userDetailsService(PasswordEncoder encoder) {
            String hash = encoder.encode("reception123");
            return username -> {
                if (!username.equals("reception")) {
                    throw new UsernameNotFoundException("Unknown user: " + username);
                }
                return new BoxManagerUserDetails(1L, "reception", "Rita Reyes", Role.RECEPTIONIST, hash);
            };
        }
    }

    @Autowired private MockMvc mvc;
    @MockitoBean private DashboardService dashboardService;
    @MockitoBean private MemberService memberService;
    @MockitoBean private BookingService bookingService;
    @MockitoBean private InvoiceService invoiceService;
    @MockitoBean private PerformanceService performanceService;
    @MockitoBean private ScheduleService scheduleService;
    @MockitoBean private CoachPayService coachPayService;

    private static BoxManagerUserDetails principal(Long id, String username, String name, Role role) {
        return new BoxManagerUserDetails(id, username, name, role, "unused");
    }

    private static Member member(String first, String last, long sequence) {
        Member member = new Member(first, last, first.toLowerCase() + "@example.com", null);
        member.assignMemberCode(sequence);
        return member;
    }

    // ---------- login ----------

    @Test
    void loginPage_isPublicAndShowsTheForm() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"))
                .andExpect(content().string(containsString("name=\"username\"")))
                .andExpect(content().string(containsString("name=\"password\"")));
    }

    @Test
    void login_correctPassword_redirectsToDashboardWithTheUserRole() throws Exception {
        mvc.perform(formLogin("/login").user("reception").password("reception123"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(authenticated().withUsername("reception").withRoles("RECEPTIONIST"));
    }

    @Test
    void login_wrongPassword_staysOnLoginWithError() throws Exception {
        mvc.perform(formLogin("/login").user("reception").password("wrong"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void pageWithoutLogin_redirectsToLoginPage() throws Exception {
        mvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        verifyNoInteractions(dashboardService);
    }

    // ---------- receptionist ----------

    @Test
    void dashboard_asReceptionist_showsTheNumbersAndMembersMenu() throws Exception {
        when(dashboardService.summary(1L)).thenReturn(
                new DashboardSummary(4, List.of(), 1, 2, new BigDecimal("125.00"), new BigDecimal("300.00"), 1, 2, 3));

        mvc.perform(get("/dashboard").with(user(RECEPTION)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("125.00")))
                .andExpect(content().string(containsString("300.00")))
                .andExpect(content().string(containsString("Received this month")))
                .andExpect(content().string(containsString("href=\"/members\"")))
                .andExpect(content().string(not(containsString("href=\"/coach-pay\""))));
    }

    @Test
    void membersPage_asReceptionist_listsTheMembers() throws Exception {
        when(memberService.search(1L, null)).thenReturn(List.of(member("Laura", "Gomez", 1), member("Sofia", "Navarro", 3)));

        mvc.perform(get("/members").with(user(RECEPTION)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("MEM-0001")))
                .andExpect(content().string(containsString("Sofia Navarro")));
    }

    @Test
    void coachPayPage_asReceptionist_isForbidden() throws Exception {
        mvc.perform(get("/coach-pay").with(user(RECEPTION)))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/access-denied"));
        verifyNoInteractions(coachPayService);
    }

    // ---------- coach ----------

    @Test
    void performancePage_asHyroxCoach_showsRecordsAndOnlyTheHyroxForm() throws Exception {
        Member laura = member("Laura", "Gomez", 1);
        Coach ana = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);
        Coach marco = new Coach("Marco", "Lee", "marco@boxmanager.test", null, Specialty.STRENGTH);
        List<Long> fiveMinutes = List.of(300L, 300L, 300L, 300L, 300L, 300L, 300L, 300L);
        when(memberService.search(2L, null)).thenReturn(List.of(laura));
        when(memberService.get(2L, 1L)).thenReturn(laura);
        when(performanceService.listForMember(2L, 1L)).thenReturn(List.of(
                new HyroxRecord(laura, ana, LocalDate.of(2026, 6, 14), fiveMinutes, fiveMinutes),
                new StrengthRecord(laura, marco, LocalDate.of(2026, 6, 13), "Deadlift", new BigDecimal("120"), 3)));

        mvc.perform(get("/performance").param("memberId", "1").with(user(HYROX_COACH)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("1:20:00")))      // 16 x 5:00
                .andExpect(content().string(containsString("132.00 kg")))    // Epley: 120 x (1 + 3/30)
                .andExpect(content().string(containsString("Add HYROX record")))
                .andExpect(content().string(not(containsString("Add strength record"))));
    }

    @Test
    void membersPage_asCoach_isForbidden() throws Exception {
        mvc.perform(get("/members").with(user(HYROX_COACH))).andExpect(status().isForbidden());
    }

    // ---------- finance ----------

    @Test
    void coachPay_asFinance_showsEligibleSessionAndTotal() throws Exception {
        // The example from the brief: PerAttendeeRule €3 x 12 attendees = €36.00
        Coach ana = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);
        ClassSession session = new ClassSession(Specialty.HYROX, ana, "Room A", NOW.minusDays(2), 60, 12);
        for (int i = 0; i < 12; i++) {
            session.reserveSpot();
        }
        session.markCompleted();
        session.confirmAttendance(12);
        when(scheduleService.listCoaches(4L)).thenReturn(List.of(ana));
        when(coachPayService.calculateForCoach(eq(4L), eq(PayRuleType.PER_ATTENDEE), any(), eq(7L), any(), any()))
                .thenReturn(new CoachPayReport(ana, PayRuleType.PER_ATTENDEE, new BigDecimal("3.00"),
                        List.of(new CoachPayLine(session, true, "", new BigDecimal("36.00"))), new BigDecimal("36.00")));

        mvc.perform(post("/coach-pay").with(user(FINANCE)).with(csrf())
                        .param("ruleType", "PER_ATTENDEE").param("rate", "3.00").param("coachId", "7")
                        .param("from", "2026-06-01").param("to", "2026-06-14"))
                .andExpect(status().isOk())
                .andExpect(view().name("coach-pay/index"))
                .andExpect(content().string(containsString("12 × € 3.00")))
                .andExpect(content().string(containsString("Total to pay")))
                .andExpect(content().string(containsString("€ 36.00")));
    }

    @Test
    void coachPay_withoutCsrfToken_isRejected() throws Exception {
        mvc.perform(post("/coach-pay").with(user(FINANCE))
                        .param("ruleType", "PER_ATTENDEE").param("rate", "3.00").param("coachId", "7")
                        .param("from", "2026-06-01").param("to", "2026-06-14"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(coachPayService);
    }
}
