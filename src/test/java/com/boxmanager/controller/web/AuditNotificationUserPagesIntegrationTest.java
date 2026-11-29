package com.boxmanager.controller.web;

import com.boxmanager.dto.AuditEntryResponse;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Role;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.AuditEntryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Audit log (FINANCE, SYS_ADMIN), notifications (RECEPTIONIST, SYS_ADMIN) and users (SYS_ADMIN) pages,
 * plus the REST endpoint for role changes. Role changes are made on new users created by the test,
 * never on the sample accounts other tests log in with.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditNotificationUserPagesIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private AppUserRepository users;
    @Autowired private AuditEntryRepository audit;

    private AppUser sampleUser(String username) {
        return users.findByUsername(username).orElseThrow();
    }

    private AppUser newUser(String username, Role role) {
        return users.save(new AppUser(username, "Temp " + username, role, "not-a-real-hash"));
    }

    // ---------- audit log ----------

    @Test
    @WithUserDetails("finance")
    @SuppressWarnings("unchecked")
    void auditLog_asFinance_showsEntriesNewestFirst() throws Exception {
        MvcResult result = mvc.perform(get("/audit"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("PAYMENT_RECORDED")))
                .andExpect(content().string(containsString("plan Unlimited (previous month)")))
                .andReturn();

        List<AuditEntryResponse> entries = (List<AuditEntryResponse>) result.getModelAndView().getModel().get("entries");
        assertThat(entries).isNotEmpty()
                .isSortedAccordingTo(Comparator.comparing(AuditEntryResponse::timestamp).reversed());
    }

    @Test
    @WithUserDetails("admin")
    void auditLog_filteredByAction_showsOnlyThatAction() throws Exception {
        // Sofia's sample invoice is an INVOICE_CREATED entry, so it disappears when filtering on payments
        mvc.perform(get("/audit").param("action", "PAYMENT_RECORDED"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("outstanding 0.00 (paid 90.00)")))
                .andExpect(content().string(not(containsString("plan Unlimited (previous month)"))));
    }

    @Test
    @WithUserDetails("reception")
    void auditLog_asReceptionist_isForbidden() throws Exception {
        mvc.perform(get("/audit")).andExpect(status().isForbidden());
    }

    // ---------- notifications ----------

    @Test
    @WithUserDetails("reception")
    void sendReminders_twice_secondRunSendsNothing() throws Exception {
        mvc.perform(post("/notifications/reminders").with(csrf()))
                .andExpect(redirectedUrl("/notifications"))
                .andExpect(flash().attributeExists("successMessage"));

        // Each reminder is sent only once (business rule 4)
        mvc.perform(post("/notifications/reminders").with(csrf()))
                .andExpect(redirectedUrl("/notifications"))
                .andExpect(flash().attribute("successMessage", containsString("No reminders to send")));

        mvc.perform(get("/notifications").param("channel", "REMINDER"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Send reminders now")));
    }

    @Test
    @WithUserDetails("admin")
    void notifications_asAdmin_showsFilters() throws Exception {
        mvc.perform(get("/notifications"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Waitlist promotion")))
                .andExpect(content().string(containsString("Session cancelled")));
    }

    @Test
    @WithUserDetails("finance")
    void notifications_asFinance_isForbidden() throws Exception {
        mvc.perform(get("/notifications")).andExpect(status().isForbidden());
        mvc.perform(post("/notifications/reminders").with(csrf())).andExpect(status().isForbidden());
    }

    // ---------- users ----------

    @Test
    @WithUserDetails("admin")
    void users_asAdmin_listsAccountsAndProtectsOwnRole() throws Exception {
        mvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("reception")))
                .andExpect(content().string(containsString("strengthcoach")))
                .andExpect(content().string(containsString("You cannot change your own role.")))
                .andExpect(content().string(not(containsString("passwordHash"))));
    }

    @Test
    @WithUserDetails("admin")
    void changeRole_asAdmin_savesAndAudits() throws Exception {
        AppUser temp = newUser("temp.role", Role.RECEPTIONIST);

        mvc.perform(post("/users/{id}/role", temp.getId()).with(csrf()).param("role", "FINANCE"))
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attribute("successMessage", containsString("is now FINANCE")));

        assertThat(users.findById(temp.getId()).orElseThrow().getRole()).isEqualTo(Role.FINANCE);
        assertThat(audit.findAll()).anyMatch(e -> e.getAction().equals("USER_ROLE_CHANGED")
                && e.getEntity().equals("User temp.role") && "RECEPTIONIST".equals(e.getOldValue())
                && "FINANCE".equals(e.getNewValue()) && e.getUserName().equals("admin"));
    }

    @Test
    @WithUserDetails("admin")
    void changeRole_ownRole_returnsWithRedAlert() throws Exception {
        AppUser admin = sampleUser("admin");

        mvc.perform(post("/users/{id}/role", admin.getId()).with(csrf())
                        .header("Referer", "http://localhost/users").param("role", "FINANCE"))
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attribute("errorMessage", containsString("You cannot change your own role")));

        assertThat(users.findById(admin.getId()).orElseThrow().getRole()).isEqualTo(Role.SYS_ADMIN);
    }

    @Test
    @WithUserDetails("finance")
    void users_asFinance_isForbidden() throws Exception {
        mvc.perform(get("/users")).andExpect(status().isForbidden());
    }

    // ---------- REST API ----------

    @Test
    void changeRoleApi_asAdmin_returnsUpdatedUser_andReceptionistGets403() throws Exception {
        AppUser temp = newUser("temp.api", Role.STRENGTH_COACH);
        String body = "{\"role\":\"HYROX_COACH\"}";

        mvc.perform(put("/api/users/{id}/role", temp.getId()).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-User-Id", sampleUser("admin").getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("HYROX_COACH"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mvc.perform(put("/api/users/{id}/role", temp.getId()).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-User-Id", sampleUser("reception").getId()))
                .andExpect(status().isForbidden());
    }
}
