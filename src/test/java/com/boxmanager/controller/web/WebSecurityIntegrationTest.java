package com.boxmanager.controller.web;

import com.boxmanager.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Login, layout and access rules on the full application with the sample users
 * (password = username + "123").
 */
@SpringBootTest
@AutoConfigureMockMvc
class WebSecurityIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private AppUserRepository users;

    // ---------- web: login / logout ----------

    @Test
    void loginPage_isPublicAndHasCsrfProtectedForm() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sign in to BoxManager")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void formLogin_correctPassword_redirectsToDashboardWithRole() throws Exception {
        mvc.perform(formLogin("/login").user("reception").password("reception123"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(authenticated().withUsername("reception").withRoles("RECEPTIONIST"));
    }

    @Test
    void formLogin_wrongPassword_staysOnLoginWithError() throws Exception {
        mvc.perform(formLogin("/login").user("reception").password("wrong"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void dashboard_anonymous_redirectsToLogin() throws Exception {
        mvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @WithUserDetails("reception")
    void logout_redirectsToLoginPage() throws Exception {
        mvc.perform(post("/logout").with(csrf()))
                .andExpect(redirectedUrl("/login?logout"));
    }

    // ---------- web: layout and role-filtered menu ----------

    @Test
    @WithUserDetails("reception")
    void dashboard_asReceptionist_showsStatsUserAndOnlyReceptionMenu() throws Exception {
        mvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Registered members")))
                .andExpect(content().string(containsString("Total outstanding balance")))
                .andExpect(content().string(containsString("Today's schedule")))
                .andExpect(content().string(containsString("Rita Reyes")))
                .andExpect(content().string(containsString(">Members</a>")))
                .andExpect(content().string(containsString(">Schedule</a>")))
                .andExpect(content().string(not(containsString(">Coach pay</a>"))))
                .andExpect(content().string(not(containsString(">Billing</a>"))))
                .andExpect(content().string(not(containsString(">Users</a>"))));
    }

    @Test
    @WithUserDetails("finance")
    void dashboard_asFinance_showsFinanceMenuOnly() throws Exception {
        mvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Billing</a>")))
                .andExpect(content().string(containsString(">Coach pay</a>")))
                .andExpect(content().string(containsString(">Audit log</a>")))
                .andExpect(content().string(not(containsString(">Members</a>"))));
    }

    @Test
    @WithUserDetails("reception")
    void coachPayPage_asReceptionist_isForbidden() throws Exception {
        mvc.perform(get("/coach-pay"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/access-denied"));
    }

    @Test
    @WithUserDetails("reception")
    void accessDeniedPage_rendersFriendly403() throws Exception {
        mvc.perform(get("/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Access denied")));
    }

    // ---------- API: HTTP Basic or X-User-Id ----------

    @Test
    void api_withHttpBasic_actsAsThatUser() throws Exception {
        mvc.perform(get("/api/audit").with(httpBasic("finance", "finance123")))
                .andExpect(status().isOk());
    }

    @Test
    void api_withHttpBasicOfReceptionist_auditIsForbidden() throws Exception {
        mvc.perform(get("/api/audit").with(httpBasic("reception", "reception123")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void api_withXUserIdHeader_stillWorks() throws Exception {
        Long receptionId = users.findByUsername("reception").orElseThrow().getId();

        mvc.perform(get("/api/dashboard").header("X-User-Id", receptionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").isNumber());
    }

    @Test
    void api_wrongBasicPassword_returns401InErrorFormat() throws Exception {
        mvc.perform(get("/api/dashboard").with(httpBasic("finance", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid username or password"))
                .andExpect(jsonPath("$.path").value("/api/dashboard"));
    }

    @Test
    void api_withoutAnyCredentials_returns403() throws Exception {
        mvc.perform(get("/api/dashboard"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Missing X-User-Id header or HTTP Basic credentials"));
    }
}
