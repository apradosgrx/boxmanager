package com.boxmanager.controller.web;

import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The public sign-up page: a new client registers, is logged in at once, and can log in again later. */
@SpringBootTest
@AutoConfigureMockMvc
class ClientRegistrationIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private PersonRepository people;

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder register(
            String first, String email, String password, String confirm) {
        return post("/register").with(csrf())
                .param("firstName", first).param("lastName", "Newcomer").param("email", email)
                .param("phone", "").param("password", password).param("confirmPassword", confirm);
    }

    @Test
    void registerPage_isPublic() throws Exception {
        mvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Create your account")));
    }

    @Test
    void register_withValidData_createsAClientLogsThemInAndShowsTheirHome() throws Exception {
        // Act
        MvcResult result = mvc.perform(register("Eva", "eva.newcomer@example.com", "secret-pass-1", "secret-pass-1"))
                .andExpect(redirectedUrl("/dashboard"))
                .andReturn();

        // Assert: a CLIENT with a member code, the email as login, and only a BCrypt hash stored
        Person saved = people.findByUsername("eva.newcomer@example.com").orElseThrow();
        assertThat(saved).isInstanceOf(Member.class);
        assertThat(saved.getRole()).isEqualTo(Role.CLIENT);
        assertThat(((Member) saved).getMemberCode()).startsWith("MEM-");
        assertThat(saved.getPasswordHash()).startsWith("$2").doesNotContain("secret-pass-1");

        // The same session is already logged in: /dashboard sends a client to their home page
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(get("/my/home").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hi, Eva!")))
                .andExpect(content().string(containsString("You have no plan yet")));
    }

    @Test
    void register_thenLoginAgainWithTheEmailInOtherLetterCase_works() throws Exception {
        mvc.perform(register("Mia", "Mia.Newcomer@Example.com", "another-pass-1", "another-pass-1"))
                .andExpect(redirectedUrl("/dashboard"));

        mvc.perform(formLogin("/login").user("MIA.NEWCOMER@EXAMPLE.COM").password("another-pass-1"))
                .andExpect(authenticated().withRoles("CLIENT"));
    }

    @Test
    void register_withDifferentPasswords_showsAnErrorAndCreatesNothing() throws Exception {
        mvc.perform(register("Ana", "ana.newcomer@example.com", "secret-pass-1", "secret-pass-2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("The two passwords are not the same")))
                .andExpect(content().string(containsString("ana.newcomer@example.com"))) // typed values stay
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("secret-pass-1"))));

        assertThat(people.findByUsername("ana.newcomer@example.com")).isEmpty();
    }

    @Test
    void register_withShortPasswordOrBadEmail_showsErrors() throws Exception {
        mvc.perform(register("Ana", "not-an-email", "short", "short"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("must have between 8 and 72 characters")))
                .andExpect(content().string(containsString("must be a well-formed email address")));
    }

    @Test
    void register_withAnEmailAlreadyInUse_showsAnErrorOnTheEmail() throws Exception {
        // laura.gomez@example.com is the email of the sample client Laura (registered at the front desk)
        mvc.perform(register("Laura", "laura.gomez@example.com", "secret-pass-1", "secret-pass-1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("That email is already registered")));

        assertThat(people.findByUsername("laura.gomez@example.com")).isEmpty();
    }

    @Test
    void loginPage_offersToCreateAnAccount() throws Exception {
        mvc.perform(get("/login")).andExpect(content().string(containsString("Create your account")));
    }
}
