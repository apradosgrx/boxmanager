package com.boxmanager.controller.web;

import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.repository.NotificationLogRepository;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.MembershipService;
import com.boxmanager.service.RenewalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.TestExecutionEvent;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cancelling and keeping a membership, and the automatic renewal. It has its own Spring context (and so its own
 * database) because renewing touches every member whose plan has ended.
 */
@SpringBootTest(properties = "boxmanager.test.context=renewal")
@AutoConfigureMockMvc
class MembershipRenewalIntegrationTest {

    private static final String LEAVER = "leaver.client@test.example";
    private static final String STAYER = "stayer.client@test.example";

    @Autowired private MockMvc mvc;
    @Autowired private MemberService memberService;
    @Autowired private MembershipService membershipService;
    @Autowired private RenewalService renewals;
    @Autowired private MemberRepository members;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private InvoiceRepository invoices;
    @Autowired private NotificationLogRepository notifications;
    @Autowired private PersonRepository people;

    private Long receptionId() {
        return people.findByUsername("reception").orElseThrow().getId();
    }

    private Member client(String email) {
        return (Member) people.findByUsername(email).orElseThrow();
    }

    /** Two clients with a running Unlimited plan, created once. */
    @BeforeEach
    void createClients() {
        MembershipPlan unlimited = plans.findAll().stream().filter(p -> p.getName().equals("Unlimited")).findFirst().orElseThrow();
        for (String email : List.of(LEAVER, STAYER)) {
            if (people.findByUsername(email).isEmpty()) {
                Member member = memberService.signUp("Test", email.substring(0, 6), email, null, email, "initial-pass-1", true);
                membershipService.sellPlan(receptionId(), member.getId(), unlimited.getId(), LocalDate.now());
            }
            resetPlan(email);
        }
    }

    /** The tests share one database and change the plans, so every test starts from a plan that runs for a month. */
    private void resetPlan(String email) {
        Member member = client(email);
        ReflectionTestUtils.setField(member.getMembership(), "startDate", LocalDate.now());
        ReflectionTestUtils.setField(member.getMembership(), "endDate", LocalDate.now().plusDays(29));
        ReflectionTestUtils.setField(member.getMembership(), "classesUsed", 0);
        member.getMembership().resumeRenewal();
        members.save(member);
    }

    /** Makes the plan of {@code email} end yesterday, as if a month had gone by. */
    private void endYesterday(String email) {
        Member member = client(email);
        ReflectionTestUtils.setField(member.getMembership(), "startDate", LocalDate.now().minusDays(30));
        ReflectionTestUtils.setField(member.getMembership(), "endDate", LocalDate.now().minusDays(1));
        members.save(member);
    }

    @Test
    @WithUserDetails(value = LEAVER, setupBefore = TestExecutionEvent.TEST_EXECUTION)
    void client_cancelsAndKeepsTheMembership_fromMyPlan() throws Exception {
        mvc.perform(get("/my/plan"))
                .andExpect(content().string(containsString("This plan renews by itself")))
                .andExpect(content().string(containsString("Cancel membership")));

        mvc.perform(post("/my/plan/cancel").with(csrf()).param("reason", "Too expensive"))
                .andExpect(redirectedUrl("/my/plan"))
                .andExpect(flash().attribute("successMessage", containsString("Your membership is cancelled")));
        assertThat(client(LEAVER).getMembership().isCancelled()).isTrue();
        assertThat(client(LEAVER).getMembership().getCancelReason()).isEqualTo("Too expensive");
        mvc.perform(get("/my/plan"))
                .andExpect(content().string(containsString("Keep my membership")))
                .andExpect(content().string(containsString("Nothing more will be charged")));
        assertThat(notifications.findByRecipientOrderBySentAtDesc(client(LEAVER))).extracting(NotificationLog::getChannel)
                .contains("MEMBERSHIP_CANCELLED");

        mvc.perform(post("/my/plan/resume").with(csrf()))
                .andExpect(redirectedUrl("/my/plan"))
                .andExpect(flash().attribute("successMessage", containsString("Welcome back")));
        assertThat(client(LEAVER).getMembership().isCancelled()).isFalse();
    }

    @Test
    @WithUserDetails(value = LEAVER, setupBefore = TestExecutionEvent.TEST_EXECUTION)
    void cancellingTwice_showsAnErrorMessage() throws Exception {
        mvc.perform(post("/my/plan/cancel").with(csrf())).andExpect(redirectedUrl("/my/plan"));

        mvc.perform(post("/my/plan/cancel").with(csrf()).header("Referer", "http://localhost/my/plan"))
                .andExpect(redirectedUrl("/my/plan"))
                .andExpect(flash().attribute("errorMessage", containsString("already cancelled")));
        membershipService.resume(client(LEAVER).getId(), client(LEAVER).getId());
    }

    @Test
    @WithUserDetails("reception")
    void reception_cancelsAndKeepsAMembership_fromTheMemberPage() throws Exception {
        Long id = client(STAYER).getId();

        mvc.perform(get("/members/{id}", id)).andExpect(content().string(containsString("Cancel membership")));
        mvc.perform(post("/members/{id}/membership/cancel", id).with(csrf()).param("reason", "Moving away"))
                .andExpect(redirectedUrl("/members/" + id))
                .andExpect(flash().attribute("successMessage", containsString("will not renew")));
        mvc.perform(get("/members/{id}", id))
                .andExpect(content().string(containsString("Cancelled: ends")))
                .andExpect(content().string(containsString("Keep membership")));

        mvc.perform(post("/members/{id}/membership/resume", id).with(csrf())).andExpect(redirectedUrl("/members/" + id));
        assertThat(client(STAYER).getMembership().isCancelled()).isFalse();
    }

    @Test
    void automaticRenewal_renewsTheOneWhoStays_andNotTheOneWhoCancelled() {
        membershipService.cancel(client(LEAVER).getId(), client(LEAVER).getId(), "Other"); // cancels while it still runs
        endYesterday(STAYER);
        endYesterday(LEAVER);
        int invoicesBefore = invoices.findByMemberOrderByIssueDateDesc(client(STAYER)).size();

        int renewed = renewals.renewNow(receptionId());

        assertThat(renewed).isEqualTo(1);
        Member stayer = client(STAYER);
        assertThat(stayer.getMembership().getEndDate()).isEqualTo(LocalDate.now().plusMonths(1).minusDays(1));
        assertThat(stayer.getMembership().getClassesUsed()).isZero();
        List<Invoice> stayerInvoices = invoices.findByMemberOrderByIssueDateDesc(stayer);
        assertThat(stayerInvoices).hasSize(invoicesBefore + 1);
        assertThat(stayerInvoices.get(0).getAmount()).isEqualByComparingTo("90.00");
        assertThat(notifications.findByRecipientOrderBySentAtDesc(stayer)).extracting(NotificationLog::getChannel)
                .contains("PLAN_RENEWED");
        assertThat(client(LEAVER).getMembership().getEndDate()).isEqualTo(LocalDate.now().minusDays(1)); // not renewed
    }

    @Test
    void restEndpoints_cancelAndResume_forTheClientThemself() throws Exception {
        Long id = client(STAYER).getId();

        mvc.perform(post("/api/members/{id}/membership/cancel", id).header("X-User-Id", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Injury or health\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelled").value(true))
                .andExpect(jsonPath("$.autoRenew").value(false))
                .andExpect(jsonPath("$.cancelReason").value("Injury or health"));
        mvc.perform(post("/api/members/{id}/membership/resume", id).header("X-User-Id", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelled").value(false))
                .andExpect(jsonPath("$.autoRenew").value(true));
        // somebody else cannot cancel it
        Long other = client(LEAVER).getId();
        mvc.perform(post("/api/members/{id}/membership/cancel", id).header("X-User-Id", other)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("admin")
    void dashboard_countsTheMembersWhoHaveCancelled() throws Exception {
        membershipService.cancel(client(STAYER).getId(), client(STAYER).getId(), null);
        try {
            mvc.perform(get("/dashboard")).andExpect(content().string(containsString("have cancelled and will leave")));
        } finally {
            membershipService.resume(client(STAYER).getId(), client(STAYER).getId());
        }
    }
}
