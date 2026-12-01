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
                .param("phone", "").param("password", password).param("confirmPassword", confirm)
                .param("acceptWaiver", "true").param("acceptPrivacy", "true");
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
                .andExpect(content().string(containsString("must be a valid e-mail address")));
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

    // ---------- cases found by manual testing ----------

    private static final String THIRTY_EMOJIS = "\uD83D\uDCAA".repeat(30); // 30 characters, 120 bytes in UTF-8

    private boolean accountExists(String email) {
        return people.findByUsername(email).isPresent();
    }

    @Test
    void register_withAPasswordOfEmojis_thatIsTooLongInBytes_showsAMessageNotAnError500() throws Exception {
        mvc.perform(register("Emi", "emoji.password@example.com", THIRTY_EMOJIS, THIRTY_EMOJIS))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("at most 72 bytes")));

        assertThat(accountExists("emoji.password@example.com")).isFalse();
    }

    @Test
    void register_withAPasswordOf18Emojis_exactly72Bytes_isAccepted() throws Exception {
        String emojis = "\uD83D\uDCAA".repeat(18); // 72 bytes: the BCrypt limit
        mvc.perform(register("Emi", "emoji.ok@example.com", emojis, emojis)).andExpect(redirectedUrl("/dashboard"));

        assertThat(accountExists("emoji.ok@example.com")).isTrue();
    }

    @Test
    void register_withAnEmailWithoutADomainEnding_isRefused() throws Exception {
        for (String email : new String[]{"aprados@student", "a@b", "a@b.", "a@.com", "a b@example.com", "@example.com"}) {
            mvc.perform(register("Dom", email, "secret-pass-1", "secret-pass-1"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("must be a valid e-mail address")));
            assertThat(accountExists(email)).as(email).isFalse();
        }
    }

    @Test
    void register_withSpacesAroundTheEmail_trimsThemAndCreatesTheAccount() throws Exception {
        mvc.perform(register("Tri", "  trim.me@example.com  ", "secret-pass-1", "secret-pass-1"))
                .andExpect(redirectedUrl("/dashboard"));

        assertThat(accountExists("trim.me@example.com")).isTrue();
        assertThat(people.findByUsername("trim.me@example.com").orElseThrow().getEmail()).isEqualTo("trim.me@example.com");
    }

    @Test
    void register_withAnEmptyPassword_showsOneClearMessageNotTwo() throws Exception {
        String page = mvc.perform(register("Emp", "empty.password@example.com", "", ""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(page).contains("must not be blank").doesNotContain("between 8 and 72");
        assertThat(accountExists("empty.password@example.com")).isFalse();
    }

    @Test
    void register_withAnEmptyEmail_showsOnlyTheBlankMessage() throws Exception {
        String page = mvc.perform(register("Emp", "", "secret-pass-1", "secret-pass-1"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(page).contains("must not be blank").doesNotContain("valid e-mail address");
    }

    @Test
    void validationMessages_areInEnglishWhateverLanguageTheBrowserAsksFor() throws Exception {
        mvc.perform(register("", "x@example.com", "secret-pass-1", "secret-pass-1")
                        .header("Accept-Language", "es-ES,es;q=0.9"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("must not be blank")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("no debe"))));
        mvc.perform(register("A".repeat(61), "x@example.com", "secret-pass-1", "secret-pass-1")
                        .header("Accept-Language", "es-ES"))
                .andExpect(content().string(containsString("size must be between 0 and 60")));
    }

    @Test
    @org.springframework.security.test.context.support.WithUserDetails("laura")
    void register_whileSignedIn_doesNotSwitchToANewAccount() throws Exception {
        mvc.perform(register("Dup", "second.account@example.com", "secret-pass-1", "secret-pass-1"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash()
                        .attribute("warningMessage", containsString("already signed in")));

        assertThat(accountExists("second.account@example.com")).isFalse();
    }

    @Test
    @org.springframework.security.test.context.support.WithUserDetails("laura")
    void registerPage_whileSignedIn_redirectsWithAWarning() throws Exception {
        mvc.perform(get("/register"))
                .andExpect(redirectedUrl("/dashboard"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash()
                        .attribute("warningMessage", containsString("already signed in")));
    }

    // ---------- waiver and data consent at sign-up ----------

    @Test
    void register_withoutTickingTheWaiverAndPrivacyBoxes_isRefused() throws Exception {
        mvc.perform(post("/register").with(csrf())
                        .param("firstName", "Nox").param("lastName", "Boxes").param("email", "no.boxes@example.com")
                        .param("phone", "").param("password", "secret-pass-1").param("confirmPassword", "secret-pass-1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("You must accept the liability waiver to join")))
                .andExpect(content().string(containsString("You must agree to the use of your data to join")));

        assertThat(accountExists("no.boxes@example.com")).isFalse();
    }

    @Test
    void register_withTheBoxesTicked_savesWhenAndHowTheWaiverWasAccepted() throws Exception {
        mvc.perform(register("Tic", "ticked@example.com", "secret-pass-1", "secret-pass-1"))
                .andExpect(redirectedUrl("/dashboard"));

        Member saved = (Member) people.findByUsername("ticked@example.com").orElseThrow();
        assertThat(saved.hasSignedCurrentWaiver()).isTrue();
        assertThat(saved.getWaiverChannel()).isEqualTo("online");
        assertThat(saved.getPrivacyConsentAt()).isNotNull();
    }

    @Test
    void termsPage_isPublicAndShowsTheWaiverAndThePrivacyNotice() throws Exception {
        mvc.perform(get("/terms"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Liability waiver and gym rules")))
                .andExpect(content().string(containsString("How BoxManager uses your data")));
    }

    @Test
    void registerPage_hasBothCheckboxesAndLinksToTheTerms() throws Exception {
        mvc.perform(get("/register"))
                .andExpect(content().string(containsString("liability waiver and gym rules")))
                .andExpect(content().string(containsString("data-protection notice")))
                .andExpect(content().string(containsString("/terms#waiver")));
    }
}
