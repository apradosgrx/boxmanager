package com.boxmanager.controller.web;

import com.boxmanager.dto.AuditEntryResponse;
import com.boxmanager.TestPeople;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.repository.PersonRepository;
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
 * plus the REST endpoints for editing users. Changes are made on new users created by the test,
 * never on the sample accounts other tests log in with.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditNotificationUserPagesIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private PersonRepository users;
    @Autowired private AuditEntryRepository audit;

    private Person sampleUser(String username) {
        return users.findByUsername(username).orElseThrow();
    }

    private Person newUser(String username, Role role) {
        return users.save(TestPeople.of(role, username));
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
    void users_asAdmin_listsAccountsWithSaveAndDelete() throws Exception {
        mvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("reception")))
                .andExpect(content().string(containsString("strengthcoach")))
                .andExpect(content().string(containsString("Save")))
                .andExpect(content().string(not(containsString("passwordHash"))));
    }

    @Test
    @WithUserDetails("admin")
    void updateUser_asAdmin_savesAndAudits() throws Exception {
        Person temp = newUser("temp.edit", Role.RECEPTIONIST);

        mvc.perform(post("/users/{id}", temp.getId()).with(csrf())
                        .param("firstName", "Rita").param("lastName", "Edited")
                        .param("email", "rita.edited@boxmanager.test").param("phone", "+34 600 000 000"))
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attribute("successMessage", containsString("Rita Edited")));

        Person saved = users.findById(temp.getId()).orElseThrow();
        assertThat(saved.getFullName()).isEqualTo("Rita Edited");
        assertThat(saved.getEmail()).isEqualTo("rita.edited@boxmanager.test");
        assertThat(audit.findAll()).anyMatch(e -> e.getAction().equals("USER_UPDATED")
                && e.getEntity().equals("User temp.edit") && e.getUserName().equals("admin"));
    }

    @Test
    @WithUserDetails("admin")
    void updateUser_withInvalidEmail_returnsWithRedAlertAndChangesNothing() throws Exception {
        Person temp = newUser("temp.badmail", Role.FINANCE);

        mvc.perform(post("/users/{id}", temp.getId()).with(csrf())
                        .param("firstName", "Fiona").param("lastName", "Edited").param("email", "not-an-email"))
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attribute("errorMessage", containsString("Check the details")));

        assertThat(users.findById(temp.getId()).orElseThrow().getLastName()).isEqualTo("Test");
    }

    @Test
    @WithUserDetails("admin")
    void deleteClient_asAdmin_removesTheClientAndAudits() throws Exception {
        Person client = newUser("temp.client", Role.CLIENT);

        mvc.perform(post("/users/{id}/delete", client.getId()).with(csrf()))
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attribute("successMessage", containsString("was deleted")));

        assertThat(users.findById(client.getId())).isEmpty();
        assertThat(audit.findAll()).anyMatch(e -> e.getAction().equals("CLIENT_DELETED")
                && e.getEntity().equals("User temp.client") && e.getUserName().equals("admin"));
    }

    @Test
    @WithUserDetails("admin")
    void deleteStaff_asAdmin_isRefusedAndTheAccountStays() throws Exception {
        Person staff = newUser("temp.staff", Role.RECEPTIONIST);

        mvc.perform(post("/users/{id}/delete", staff.getId()).with(csrf()))
                .andExpect(status().isForbidden());

        assertThat(users.findById(staff.getId())).isPresent();
    }

    @Test
    @WithUserDetails("finance")
    void users_asFinance_isForbidden() throws Exception {
        mvc.perform(get("/users")).andExpect(status().isForbidden());
    }

    // ---------- REST API ----------

    @Test
    void updateUserApi_asAdmin_returnsUpdatedUser_andReceptionistGets403() throws Exception {
        Person temp = newUser("temp.api", Role.STRENGTH_COACH);
        String body = "{\"firstName\":\"Marco\",\"lastName\":\"Api\",\"email\":\"marco.api@boxmanager.test\"}";

        mvc.perform(put("/api/users/{id}", temp.getId()).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-User-Id", sampleUser("admin").getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("marco.api@boxmanager.test"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mvc.perform(put("/api/users/{id}", temp.getId()).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-User-Id", sampleUser("reception").getId()))
                .andExpect(status().isForbidden());
    }

    // ---------- the people page: staff first, protected staff, easy client deletion ----------

    @Test
    @WithUserDetails("admin")
    void users_listsStaffBeforeClients() throws Exception {
        String page = mvc.perform(get("/users")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page.indexOf("id=\"staff-title\"")).isPositive().isLessThan(page.indexOf("id=\"clients-title\""));
        assertThat(page.indexOf("Laura Gomez")).isGreaterThan(page.indexOf("id=\"clients-title\""));
        assertThat(page.indexOf("Sam Admin")).isLessThan(page.indexOf("id=\"clients-title\""));
    }

    @Test
    @WithUserDetails("admin")
    void users_staffRowsAreProtected_noDeleteButtonNotEvenForTheAdminHimself() throws Exception {
        String page = mvc.perform(get("/users")).andReturn().getResponse().getContentAsString();

        for (String staffUser : new String[]{"admin", "reception", "finance", "hyroxcoach", "strengthcoach"}) {
            Long id = sampleUser(staffUser).getId();
            assertThat(page).as("delete form of %s", staffUser).doesNotContain("/users/" + id + "/delete");
        }
        assertThat(page).contains("Protected");
        assertThat(page).contains("/users/" + sampleUser("laura").getId() + "/delete"); // clients can be deleted
    }

    @Test
    @WithUserDetails("admin")
    void users_aClientWhoOwesMoney_hasTheDeleteButtonDisabledAndTheAmountShown() throws Exception {
        String page = mvc.perform(get("/users")).andReturn().getResponse().getContentAsString();

        assertThat(page).doesNotContain("/users/" + sampleUser("sofia").getId() + "/delete");
        assertThat(page).contains("This client still owes money").contains("90.00");
    }

    @Test
    @WithUserDetails("admin")
    void users_searchFiltersBothGroups_andShowsAMessageWhenNothingMatches() throws Exception {
        mvc.perform(get("/users").param("q", "laura"))
                .andExpect(content().string(containsString("Laura Gomez")))
                .andExpect(content().string(not(containsString("Diego Martin"))))
                .andExpect(content().string(containsString("No staff member matches your search.")));
        mvc.perform(get("/users").param("q", "reception"))
                .andExpect(content().string(containsString("Rita Reyes")))
                .andExpect(content().string(containsString("No client matches your search.")));
        mvc.perform(get("/users").param("q", "MEM-0002"))
                .andExpect(content().string(containsString("Diego Martin")));
    }

    @Test
    @WithUserDetails("admin")
    void deleteAdmin_byTheAdminHimself_isRefusedAndTheAccountStays() throws Exception {
        Person admin = sampleUser("admin");

        mvc.perform(post("/users/{id}/delete", admin.getId()).with(csrf())).andExpect(status().isForbidden());

        assertThat(users.findById(admin.getId())).isPresent();
    }
}
