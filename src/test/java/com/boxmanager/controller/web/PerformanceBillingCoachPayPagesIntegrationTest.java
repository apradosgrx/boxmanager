package com.boxmanager.controller.web;

import com.boxmanager.model.Coach;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.AuditEntryRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.service.InvoiceService;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.PerformanceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Performance (coaches), billing (FINANCE) and coach pay (FINANCE) pages, rendered with the real
 * templates, services and sample data. Tests that change data use their own new member or invoice.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PerformanceBillingCoachPayPagesIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private AppUserRepository users;
    @Autowired private MemberRepository members;
    @Autowired private CoachRepository coaches;
    @Autowired private InvoiceRepository invoices;
    @Autowired private AuditEntryRepository audit;
    @Autowired private MemberService memberService;
    @Autowired private InvoiceService invoiceService;
    @Autowired private PerformanceService performanceService;

    // ---------- helpers ----------

    private Long userId(String username) {
        return users.findByUsername(username).orElseThrow().getId();
    }

    private Long coachId(Specialty specialty) {
        return coaches.findAll().stream().filter(c -> c.getSpecialty() == specialty).map(Coach::getId)
                .findFirst().orElseThrow();
    }

    private Member sampleMember(String code) {
        return members.findAll().stream().filter(m -> m.getMemberCode().equals(code)).findFirst().orElseThrow();
    }

    private Member newMember(String firstName) {
        return memberService.register(userId("reception"), firstName, "Pages", firstName.toLowerCase() + "@pages.test", null);
    }

    private Invoice sampleInvoice(String code) {
        return invoices.findAll().stream().filter(i -> i.getCode().equals(code)).findFirst().orElseThrow();
    }

    /**
     * A HYROX form post with every run = {@code run} seconds and every station = {@code station} seconds.
     * {@code overrides} replaces single fields, e.g. "runSplitSeconds[3]" → "" (MockMvc's param() would
     * add a second value instead of replacing the first).
     */
    private MockHttpServletRequestBuilder hyroxPost(Long memberId, String run, String station,
                                                    Map<String, String> overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("memberId", memberId.toString());
        fields.put("coachId", coachId(Specialty.HYROX).toString());
        fields.put("date", LocalDate.now().toString());
        for (int i = 0; i < 8; i++) {
            fields.put("runSplitSeconds[" + i + "]", run);
            fields.put("stationSeconds[" + i + "]", station);
        }
        fields.putAll(overrides);
        MockHttpServletRequestBuilder request = post("/performance/hyrox").with(csrf());
        fields.forEach(request::param);
        return request;
    }

    // ---------- performance ----------

    @Test
    @WithUserDetails("hyroxcoach")
    void records_asHyroxCoach_showsBothKindsButOnlyTheHyroxForm() throws Exception {
        // Laura (MEM-0001): one HYROX race (1:15:00 in total) and a Deadlift 120 kg x 3 (1RM 132.00)
        mvc.perform(get("/performance").param("memberId", sampleMember("MEM-0001").getId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("1:15:00")))
                .andExpect(content().string(containsString("Deadlift")))
                .andExpect(content().string(containsString("132.00 kg")))
                .andExpect(content().string(containsString("Add HYROX record")))
                .andExpect(content().string(not(containsString("Add strength record"))));
    }

    @Test
    @WithUserDetails("reception")
    void performancePage_asReceptionist_isForbidden() throws Exception {
        mvc.perform(get("/performance")).andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void strengthForm_asHyroxCoach_isForbidden() throws Exception {
        mvc.perform(get("/performance/strength/new")).andExpect(status().isForbidden());
        mvc.perform(post("/performance/strength").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void hyroxForm_showsEightRunsAndStations() throws Exception {
        mvc.perform(get("/performance/hyrox/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Run 8")))
                .andExpect(content().string(containsString("8. Wall Balls")))
                .andExpect(content().string(containsString("name=\"runSplitSeconds[7]\"")));
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void addHyrox_valid_savesRecordAndShowsTotal() throws Exception {
        Member member = newMember("Hyroxer");

        // 8 x 300 s runs + 8 x 240 s stations = 4320 s = 1:12:00
        mvc.perform(hyroxPost(member.getId(), "300", "240", Map.of()))
                .andExpect(redirectedUrl("/performance?memberId=" + member.getId()))
                .andExpect(flash().attribute("successMessage", containsString("HYROX total 1:12:00")));

        List<PerformanceRecord> saved = performanceService.listForMember(userId("hyroxcoach"), member.getId());
        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getSpecialty()).isEqualTo(Specialty.HYROX);
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void addHyrox_missingTime_showsFieldErrorAndKeepsValues() throws Exception {
        Member member = newMember("Blanksplit");

        mvc.perform(hyroxPost(member.getId(), "300", "240", Map.of("runSplitSeconds[3]", "")))
                .andExpect(status().isOk())
                .andExpect(view().name("performance/hyrox-form"))
                .andExpect(model().attributeHasFieldErrors("form", "runSplitSeconds[3]"))
                .andExpect(content().string(containsString("must not be null")))
                .andExpect(content().string(containsString("value=\"300\"")));

        assertThat(performanceService.listForMember(userId("hyroxcoach"), member.getId())).isEmpty();
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void addHyrox_notANumber_showsReadableFieldError() throws Exception {
        Member member = newMember("Typo");

        // Spring cannot build the list from "abc", so the error is on the whole list. The form is shown
        // again with the message from messages.properties instead of Spring's "Failed to convert..." text.
        mvc.perform(hyroxPost(member.getId(), "300", "240", Map.of("stationSeconds[5]", "abc")))
                .andExpect(status().isOk())
                .andExpect(view().name("performance/hyrox-form"))
                .andExpect(model().attributeHasFieldErrors("form", "stationSeconds"))
                .andExpect(content().string(containsString("Station times must be whole numbers of seconds")))
                .andExpect(content().string(not(containsString("Failed to convert"))));

        assertThat(performanceService.listForMember(userId("hyroxcoach"), member.getId())).isEmpty();
    }

    @Test
    @WithUserDetails("strengthcoach")
    void addStrength_valid_showsEstimatedOneRepMax() throws Exception {
        Member member = newMember("Lifter");

        mvc.perform(post("/performance/strength").with(csrf())
                        .param("memberId", member.getId().toString())
                        .param("coachId", coachId(Specialty.STRENGTH).toString())
                        .param("date", LocalDate.now().toString())
                        .param("lift", "Back Squat").param("weightKg", "100").param("reps", "5"))
                .andExpect(redirectedUrl("/performance?memberId=" + member.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Estimated 1RM: 116.67 kg")));

        mvc.perform(get("/performance").param("memberId", member.getId().toString()))
                .andExpect(content().string(containsString("116.67 kg")))
                .andExpect(content().string(containsString("Add strength record")))
                .andExpect(content().string(not(containsString("Add HYROX record"))));
    }

    @Test
    @WithUserDetails("strengthcoach")
    void addStrength_futureDateAndNoReps_showsFieldErrors() throws Exception {
        mvc.perform(post("/performance/strength").with(csrf())
                        .param("memberId", sampleMember("MEM-0002").getId().toString())
                        .param("coachId", coachId(Specialty.STRENGTH).toString())
                        .param("date", LocalDate.now().plusDays(1).toString())
                        .param("lift", "Deadlift").param("weightKg", "140").param("reps", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("performance/strength-form"))
                .andExpect(model().attributeHasFieldErrors("form", "date", "reps"))
                .andExpect(content().string(containsString("must be a date in the past or in the present")));
    }

    // ---------- billing ----------

    @Test
    @WithUserDetails("finance")
    void invoiceList_overdueFilter_showsOnlyOverdueInvoices() throws Exception {
        mvc.perform(get("/billing").param("filter", "OVERDUE"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sofia Navarro")))
                .andExpect(content().string(not(containsString("Laura Gomez"))));

        mvc.perform(get("/billing").param("filter", "PAID"))
                .andExpect(content().string(containsString("Laura Gomez")))
                .andExpect(content().string(not(containsString("Sofia Navarro"))));
    }

    @Test
    @WithUserDetails("finance")
    void invoiceDetail_showsPaymentsAndPaymentForm() throws Exception {
        // Diego's plan invoice: €70.00, €40.00 paid, €30.00 outstanding
        Invoice diego = sampleInvoice("INV-00002");

        mvc.perform(get("/billing/invoices/{id}", diego.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("€ 40.00")))
                .andExpect(content().string(containsString("€ 30.00")))
                .andExpect(content().string(containsString("Record a payment")))
                .andExpect(content().string(containsString("value=\"30.00\"")));
    }

    @Test
    @WithUserDetails("finance")
    void recordPayment_partial_updatesOutstandingAndWritesAudit() throws Exception {
        Invoice invoice = invoiceService.createInvoice("test", newMember("Payer"), new BigDecimal("50.00"), "test");

        mvc.perform(post("/billing/invoices/{id}/payments", invoice.getId()).with(csrf()).param("amount", "20.00"))
                .andExpect(redirectedUrl("/billing/invoices/" + invoice.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Still outstanding: €30.00")));

        assertThat(invoiceService.get(userId("finance"), invoice.getId()).outstanding()).isEqualByComparingTo("30.00");
        assertThat(audit.findAll()).anyMatch(entry -> entry.getAction().equals("PAYMENT_RECORDED")
                && entry.getEntity().equals("Invoice " + invoice.getCode()) && entry.getUserName().equals("finance"));
    }

    @Test
    @WithUserDetails("finance")
    void recordPayment_moreThanOutstanding_returnsWithRedAlert() throws Exception {
        Invoice invoice = invoiceService.createInvoice("test", newMember("Overpayer"), new BigDecimal("10.00"), "test");
        String page = "/billing/invoices/" + invoice.getId();

        mvc.perform(post(page + "/payments").with(csrf()).header("Referer", "http://localhost" + page)
                        .param("amount", "25.00"))
                .andExpect(redirectedUrl(page))
                .andExpect(flash().attribute("errorMessage", containsString("exceeds outstanding amount")));

        assertThat(invoiceService.get(userId("finance"), invoice.getId()).getPayments()).isEmpty();
    }

    @Test
    @WithUserDetails("finance")
    void recordPayment_blankAmount_showsFieldError() throws Exception {
        mvc.perform(post("/billing/invoices/{id}/payments", sampleInvoice("INV-00002").getId()).with(csrf())
                        .param("amount", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("billing/detail"))
                .andExpect(model().attributeHasFieldErrors("form", "amount"));
    }

    @Test
    @WithUserDetails("reception")
    void billingPage_asReceptionist_isForbidden() throws Exception {
        mvc.perform(get("/billing")).andExpect(status().isForbidden());
    }

    // ---------- coach pay ----------

    @Test
    @WithUserDetails("reception")
    void coachPayPage_asReceptionist_isForbidden() throws Exception {
        mvc.perform(get("/coach-pay")).andExpect(status().isForbidden());
        mvc.perform(post("/coach-pay").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("finance")
    void coachPayPage_asFinance_showsForm() throws Exception {
        mvc.perform(get("/coach-pay"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Per attendee (fee × attendees)")))
                .andExpect(content().string(containsString("Marco Lee (STRENGTH)")));
    }

    @Test
    @WithUserDetails("finance")
    void calculate_perAttendee_showsEligibleTotalAndGreysOutIneligible() throws Exception {
        // Marco, last 3 days: 2 days ago 4 attended + confirmed (eligible); yesterday 18:00 not confirmed
        mvc.perform(post("/coach-pay").with(csrf())
                        .param("ruleType", "PER_ATTENDEE").param("rate", "3.00")
                        .param("coachId", coachId(Specialty.STRENGTH).toString())
                        .param("from", LocalDate.now().minusDays(3).toString())
                        .param("to", LocalDate.now().minusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("4 × € 3.00")))
                .andExpect(content().string(containsString("Not paid: Attendance is not confirmed")))
                .andExpect(content().string(containsString("bm-row-muted")))
                .andExpect(content().string(containsString("1 of 2 session(s) eligible")))
                .andExpect(content().string(containsString("€ 12.00")));
    }

    @Test
    @WithUserDetails("finance")
    void calculate_zeroRate_returnsWithRedAlert() throws Exception {
        mvc.perform(post("/coach-pay").with(csrf()).header("Referer", "http://localhost/coach-pay")
                        .param("ruleType", "PER_CLASS").param("rate", "0")
                        .param("coachId", coachId(Specialty.HYROX).toString())
                        .param("from", LocalDate.now().minusDays(7).toString())
                        .param("to", LocalDate.now().toString()))
                .andExpect(redirectedUrl("/coach-pay"))
                .andExpect(flash().attribute("errorMessage", containsString("must be a positive amount")));
    }

    @Test
    @WithUserDetails("finance")
    void calculate_missingCoach_showsFieldError() throws Exception {
        mvc.perform(post("/coach-pay").with(csrf())
                        .param("ruleType", "PER_CLASS").param("rate", "40")
                        .param("coachId", "")
                        .param("from", LocalDate.now().minusDays(7).toString())
                        .param("to", LocalDate.now().toString()))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "coachId"))
                .andExpect(model().attributeDoesNotExist("report"));
    }
}
