package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.model.Member;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.model.PasswordResetToken;
import com.boxmanager.repository.NotificationLogRepository;
import com.boxmanager.repository.PasswordResetTokenRepository;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "I forgot my password": the one-time link, who gets it, and what the log (read by staff) must not hold. */
@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetIntegrationTest {

    private static final String EMAIL = "reset.client@test.example";

    @Autowired private PasswordResetService passwordReset;
    @Autowired private MemberService memberService;
    @Autowired private PersonRepository people;
    @Autowired private PasswordResetTokenRepository tokens;
    @Autowired private NotificationLogRepository logs;
    @Autowired private PasswordEncoder encoder;
    @Autowired private MockMvc mvc;

    @BeforeEach
    void createClient() {
        if (people.findByUsername(EMAIL).isEmpty()) {
            memberService.signUp("Reset", "Client", EMAIL, null, EMAIL, "old-password-1");
        }
        tokens.deleteAll();
    }

    private Member client() {
        return (Member) people.findByUsername(EMAIL).orElseThrow();
    }

    private List<PasswordResetToken> openTokens() {
        return tokens.findByPersonAndUsedFalse(client());
    }

    @Test
    void requestReset_forAClient_createsOneLinkAndKeepsTheSecretOutOfTheLog() {
        passwordReset.requestReset(EMAIL);

        assertThat(openTokens()).hasSize(1);
        String token = openTokens().get(0).getToken();
        assertThat(token).hasSize(64);
        List<NotificationLog> sent = logs.findByRecipientOrderBySentAtDesc(client()).stream()
                .filter(n -> n.getChannel().equals(NotificationSender.CHANNEL_PASSWORD_RESET)).toList();
        assertThat(sent).isNotEmpty();
        assertThat(sent).allSatisfy(n -> assertThat(n.getMessage()).doesNotContain(token).doesNotContain("reset-password"));
    }

    @Test
    void requestReset_forUnknownEmailOrStaffOrBlank_createsNothingAndSaysNothing() {
        passwordReset.requestReset("nobody@test.example");
        passwordReset.requestReset("admin");
        passwordReset.requestReset("   ");
        passwordReset.requestReset(null);

        assertThat(tokens.count()).isZero();
    }

    @Test
    void requestReset_twice_onlyTheNewestLinkWorks() {
        passwordReset.requestReset(EMAIL);
        String first = openTokens().get(0).getToken();
        passwordReset.requestReset(EMAIL);

        assertThat(openTokens()).hasSize(1);
        assertThat(passwordReset.isValid(first)).isFalse();
        assertThat(passwordReset.isValid(openTokens().get(0).getToken())).isTrue();
    }

    @Test
    void reset_changesThePassword_andTheLinkWorksOnlyOnce() {
        passwordReset.requestReset(EMAIL);
        String token = openTokens().get(0).getToken();

        passwordReset.reset(token, "new-password-1");

        assertThat(encoder.matches("new-password-1", client().getPasswordHash())).isTrue();
        assertThat(encoder.matches("old-password-1", client().getPasswordHash())).isFalse();
        assertThatThrownBy(() -> passwordReset.reset(token, "another-pass-1")).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void reset_withAnExpiredOrUnknownLink_isRefused() {
        tokens.save(new PasswordResetToken("expired-token", client(), LocalDateTime.now().minusMinutes(1)));

        assertThatThrownBy(() -> passwordReset.reset("expired-token", "new-password-1"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> passwordReset.reset("no-such-token", "new-password-1"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> passwordReset.reset(null, "new-password-1")).isInstanceOf(InvalidRequestException.class);
        assertThat(passwordReset.isValid("expired-token")).isFalse();
    }

    @Test
    void reset_withAShortPassword_isRefusedAndTheLinkStaysUsable() {
        passwordReset.requestReset(EMAIL);
        String token = openTokens().get(0).getToken();

        assertThatThrownBy(() -> passwordReset.reset(token, "short")).isInstanceOf(InvalidRequestException.class);

        assertThat(passwordReset.isValid(token)).isTrue();
    }

    // ---------- the pages ----------

    @Test
    void pages_arePublic() throws Exception {
        mvc.perform(get("/forgot-password")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Forgot your password?")));
        mvc.perform(get("/login")).andExpect(content().string(containsString("Forgot your password?")));
        mvc.perform(get("/reset-password").param("token", "bad"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("not valid any more")));
    }

    @Test
    void forgotPassword_givesTheSameAnswerForKnownAndUnknownEmails() throws Exception {
        for (String email : List.of(EMAIL, "nobody@test.example")) {
            mvc.perform(post("/forgot-password").with(csrf()).param("email", email))
                    .andExpect(redirectedUrl("/login"))
                    .andExpect(flash().attribute("successMessage", containsString("If that e-mail belongs to an account")));
        }
    }

    @Test
    void wholeFlow_askForLink_chooseNewPassword_thenSignInWithIt() throws Exception {
        mvc.perform(post("/forgot-password").with(csrf()).param("email", EMAIL)).andExpect(redirectedUrl("/login"));
        String token = openTokens().get(0).getToken();

        mvc.perform(get("/reset-password").param("token", token))
                .andExpect(content().string(containsString("Choose a new password")))
                .andExpect(content().string(containsString("Change my password")));
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", "brand-new-pass-9").param("confirmPassword", "different"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("The two passwords are not the same")));
        mvc.perform(post("/reset-password").with(csrf()).param("token", token)
                        .param("password", "brand-new-pass-9").param("confirmPassword", "brand-new-pass-9"))
                .andExpect(redirectedUrl("/login"));

        mvc.perform(formLogin("/login").user(EMAIL).password("brand-new-pass-9")).andExpect(authenticated());
    }

    @Test
    void reset_withAPasswordOfEmojisTooLongInBytes_isRefusedAndTheLinkStaysUsable() {
        passwordReset.requestReset(EMAIL);
        String token = openTokens().get(0).getToken();

        assertThatThrownBy(() -> passwordReset.reset(token, "\uD83D\uDCAA".repeat(30)))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("bytes");

        assertThat(passwordReset.isValid(token)).isTrue();
    }
}
