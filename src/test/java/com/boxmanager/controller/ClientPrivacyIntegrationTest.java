package com.boxmanager.controller;

import com.boxmanager.model.Member;
import com.boxmanager.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A client who calls the REST API with their own login may use only what belongs to them. Every URL here is
 * something a client must NOT see: other clients, the gym's totals, the audit log, other people's bookings.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ClientPrivacyIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private MemberRepository members;

    private Long idOf(String memberCode) {
        Member member = members.findByMemberCode(memberCode).orElseThrow();
        return member.getId();
    }

    @Test
    void client_cannotListOrOpenOtherClients() throws Exception {
        mvc.perform(get("/api/members").with(httpBasic("laura", "laura123"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/members/{id}", idOf("MEM-0002")).with(httpBasic("laura", "laura123")))
                .andExpect(status().isForbidden());
    }

    @Test
    void client_canOpenTheirOwnMemberRecord() throws Exception {
        mvc.perform(get("/api/members/{id}", idOf("MEM-0001")).with(httpBasic("laura", "laura123")))
                .andExpect(status().isOk());
    }

    @Test
    void client_cannotSeeTheBookingsOfOtherClientsOrTheNamesInAClass() throws Exception {
        mvc.perform(get("/api/members/{id}/bookings", idOf("MEM-0002")).with(httpBasic("laura", "laura123")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/sessions/1/bookings").with(httpBasic("laura", "laura123")))
                .andExpect(status().isForbidden());
    }

    @Test
    void client_cannotSeeTheGymTotalsTheAuditLogOrNotifications() throws Exception {
        for (String url : new String[]{"/api/dashboard", "/api/audit", "/api/notifications", "/api/invoices",
                "/api/users"}) {
            mvc.perform(get(url).with(httpBasic("laura", "laura123"))).andExpect(status().isForbidden());
        }
    }

    @Test
    void client_cannotSeeAnotherClientsInvoicesOrResults() throws Exception {
        mvc.perform(get("/api/members/{id}/invoices", idOf("MEM-0002")).with(httpBasic("laura", "laura123")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/performance-records").param("memberId", String.valueOf(idOf("MEM-0002")))
                        .with(httpBasic("laura", "laura123")))
                .andExpect(status().isForbidden());
    }

    @Test
    void client_canSeeTheirOwnInvoicesAndResults() throws Exception {
        mvc.perform(get("/api/members/{id}/invoices", idOf("MEM-0001")).with(httpBasic("laura", "laura123")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/performance-records").param("memberId", String.valueOf(idOf("MEM-0001")))
                        .with(httpBasic("laura", "laura123")))
                .andExpect(status().isOk());
    }

    @Test
    void wrongPassword_isRejectedWith401() throws Exception {
        mvc.perform(get("/api/members/{id}", idOf("MEM-0001")).with(httpBasic("laura", "wrong-password")))
                .andExpect(status().isUnauthorized());
    }
}
