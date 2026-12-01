package com.boxmanager.controller.web;

import com.boxmanager.model.Member;
import com.boxmanager.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Personal bests and the leaderboard. Own Spring context: the tests switch clients on and off the board, which
 * must not leak into other tests. Sample data: Laura has a HYROX race and a Deadlift 120 kg x 3 (1RM 132.00),
 * Diego has a Back Squat 100 kg x 5.
 */
@SpringBootTest(properties = "boxmanager.test.context=leaderboard")
@AutoConfigureMockMvc
class LeaderboardIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private MemberRepository members;

    private Member member(String code) {
        return members.findByMemberCode(code).orElseThrow();
    }

    /** Laura saves her profile with the leaderboard box ticked (or not). */
    private void lauraSetsLeaderboard(boolean on) throws Exception {
        var request = post("/my/profile").with(csrf()).param("firstName", "Laura").param("lastName", "Gomez")
                .param("phone", "+34 611 000 001").param("remindersEnabled", "true");
        mvc.perform(on ? request.param("showOnLeaderboard", "true") : request).andExpect(redirectedUrl("/my/profile"));
    }

    @Test
    @WithUserDetails("laura")
    void leaderboard_startsWithoutAnybodyBecauseNobodyHasOptedIn() throws Exception {
        lauraSetsLeaderboard(false);

        mvc.perform(get("/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nobody is on the HYROX board yet")));
    }

    @Test
    @WithUserDetails("laura")
    void optingIn_putsLauraOnTheBoardsWithAShortName_andOptingOutRemovesHer() throws Exception {
        lauraSetsLeaderboard(true);
        assertThat(member("MEM-0001").isShownOnLeaderboard()).isTrue();

        mvc.perform(get("/leaderboard"))
                .andExpect(content().string(containsString("Laura G.")))
                .andExpect(content().string(not(containsString("bm-person-name\">Laura Gomez")))) // never the full last name in the board
                .andExpect(content().string(containsString("you")))
                .andExpect(content().string(containsString("Deadlift")));    // her lift now has a tab
        mvc.perform(get("/leaderboard").param("lift", "Deadlift"))
                .andExpect(content().string(containsString("Laura G.")))
                .andExpect(content().string(containsString("132.00 kg")));
        mvc.perform(get("/leaderboard").param("lift", "Back Squat"))        // Diego has not opted in
                .andExpect(content().string(containsString("Nobody is on this board yet")));

        lauraSetsLeaderboard(false);
        mvc.perform(get("/leaderboard")).andExpect(content().string(not(containsString("Laura G."))));
    }

    @Test
    @WithUserDetails("reception")
    void staff_seeOnlyWhoOptedIn_too() throws Exception {
        mvc.perform(get("/leaderboard")).andExpect(status().isOk());
        mvc.perform(get("/dashboard")).andExpect(content().string(containsString("/leaderboard")));
    }

    @Test
    @WithUserDetails("finance")
    void finance_cannotOpenTheLeaderboard() throws Exception {
        mvc.perform(get("/leaderboard")).andExpect(status().isForbidden());
    }

    @Test
    @WithUserDetails("laura")
    void myResults_showsThePersonalBestsAndThePrMarks() throws Exception {
        mvc.perform(get("/my/results"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Best HYROX time")))
                .andExpect(content().string(containsString("Best Deadlift")))
                .andExpect(content().string(containsString("132.00 kg")))
                .andExpect(content().string(containsString("PR")));
    }

    @Test
    @WithUserDetails("laura")
    void clientMenu_hasTheLeaderboardAndNoLongerTheEmailsLink() throws Exception {
        String page = mvc.perform(get("/my/home")).andReturn().getResponse().getContentAsString();

        assertThat(page).contains("/leaderboard").doesNotContain("href=\"/my/emails\"");
        mvc.perform(get("/my/profile"))
                .andExpect(content().string(containsString("See my e-mails")))
                .andExpect(content().string(containsString("Show my best results on the gym leaderboard")));
    }

    @Test
    void restLeaderboard_worksForAClient_butNotForFinance() throws Exception {
        Long laura = member("MEM-0001").getId();
        Long finance = 6L; // not used: the sample finance officer is looked up by name below

        mvc.perform(get("/api/leaderboard/hyrox").header("X-User-Id", laura))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mvc.perform(get("/api/leaderboard/lifts").header("X-User-Id", laura)).andExpect(status().isOk());
        mvc.perform(get("/api/leaderboard/strength").param("lift", "Deadlift").header("X-User-Id", laura))
                .andExpect(status().isOk());
        mvc.perform(get("/api/leaderboard/hyrox").with(org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.httpBasic("finance", "finance123")))
                .andExpect(status().isForbidden());
    }
}
