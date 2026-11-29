package com.boxmanager.controller.web;

import com.boxmanager.dto.CreateSessionRequest;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.MembershipService;
import com.boxmanager.service.ScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** Members, memberships and schedule pages, rendered with the real templates and sample data. */
@SpringBootTest
@AutoConfigureMockMvc
class MemberAndSchedulePagesIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private AppUserRepository users;
    @Autowired private MemberRepository members;
    @Autowired private MembershipPlanRepository plans;
    @Autowired private CoachRepository coaches;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private MemberService memberService;
    @Autowired private MembershipService membershipService;
    @Autowired private ScheduleService scheduleService;

    private Long receptionId() {
        return users.findByUsername("reception").orElseThrow().getId();
    }

    private Long planId(String name) {
        return plans.findAll().stream().filter(p -> p.getName().equals(name)).map(MembershipPlan::getId)
                .findFirst().orElseThrow();
    }

    private Long coachId(Specialty specialty) {
        return coaches.findAll().stream().filter(c -> c.getSpecialty() == specialty).map(Coach::getId)
                .findFirst().orElseThrow();
    }

    private Member newMember(String firstName) {
        return memberService.register(receptionId(), firstName, "Pages", firstName.toLowerCase() + "@pages.test", null);
    }

    // ---------- members ----------

    @Test
    @WithUserDetails("reception")
    void membersList_searchFiltersByName() throws Exception {
        mvc.perform(get("/members").param("q", "navarro"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sofia Navarro")))
                .andExpect(content().string(not(containsString("Laura Gomez"))));
    }

    @Test
    @WithUserDetails("reception")
    void registerMember_invalidInput_showsFieldErrorsAndKeepsInput() throws Exception {
        long before = members.count();

        mvc.perform(post("/members").with(csrf())
                        .param("firstName", "").param("lastName", "Kept").param("email", "not-an-email").param("phone", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("members/form"))
                .andExpect(content().string(containsString("is-invalid")))
                .andExpect(content().string(containsString("must not be blank")))
                .andExpect(content().string(containsString("must be a well-formed email address")))
                .andExpect(content().string(containsString("value=\"Kept\"")));
        assertThat(members.count()).isEqualTo(before);
    }

    @Test
    @WithUserDetails("reception")
    void registerMember_validInput_redirectsToDetailWithGreenMessage() throws Exception {
        mvc.perform(post("/members").with(csrf())
                        .param("firstName", "Nora").param("lastName", "Web").param("email", "nora.web@example.com")
                        .param("phone", "+34 600 123 456"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/members/*"))
                .andExpect(flash().attribute("successMessage",
                        allOf(startsWith("Nora Web registered as MEM-"), containsString("sell a plan"))));
    }

    @Test
    @WithUserDetails("reception")
    void memberDetail_overdueMember_showsOverdueWarning() throws Exception {
        Long sofiaId = members.findByMemberCode("MEM-0003").orElseThrow().getId();

        mvc.perform(get("/members/{id}", sofiaId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sofia Navarro")))
                .andExpect(content().string(containsString("Overdue")))
                .andExpect(content().string(containsString("cannot book until it is paid")));
    }

    @Test
    @WithUserDetails("reception")
    void memberDetail_unknownMember_shows404Page() throws Exception {
        mvc.perform(get("/members/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Member not found: 999999")));
    }

    // ---------- memberships ----------

    @Test
    @WithUserDetails("reception")
    void sellPlan_withoutChoosingPlan_showsError() throws Exception {
        Member member = newMember("Nochoice");

        mvc.perform(post("/members/{id}/membership", member.getId()).with(csrf()).param("startDate", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("memberships/sell"))
                .andExpect(content().string(containsString("Choose a plan.")));
    }

    @Test
    @WithUserDetails("reception")
    void sellThenUpgradeThenFreeze_fullMembershipFlow() throws Exception {
        Member member = newMember("Flow");

        // Sell a Drop-In
        mvc.perform(post("/members/{id}/membership", member.getId()).with(csrf())
                        .param("planId", planId("Drop-In").toString()).param("startDate", LocalDate.now().toString()))
                .andExpect(redirectedUrl("/members/" + member.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Plan Drop-In sold")));

        // Preview the upgrade: the charge is shown before confirming
        mvc.perform(get("/members/{id}/membership/upgrade", member.getId())
                        .param("newPlanId", planId("Unlimited").toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Prorated charge")))
                .andExpect(content().string(containsString("Confirm upgrade")))
                .andExpect(content().string(containsString("€ ")));

        // Confirm
        mvc.perform(post("/members/{id}/membership/upgrade", member.getId()).with(csrf())
                        .param("newPlanId", planId("Unlimited").toString()))
                .andExpect(redirectedUrl("/members/" + member.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Plan ")));
        assertThat(members.findById(member.getId()).orElseThrow().getMembership().getPlan().getName())
                .isEqualTo("Unlimited");

        // Freeze
        mvc.perform(post("/members/{id}/membership/freeze", member.getId()).with(csrf()))
                .andExpect(redirectedUrl("/members/" + member.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Membership frozen")));
        mvc.perform(get("/members/{id}", member.getId()))
                .andExpect(content().string(containsString("No: membership is frozen")))
                .andExpect(content().string(containsString(">Unfreeze</button>")))
                .andExpect(content().string(not(containsString(">Freeze</button>"))));

        // Unfreeze
        mvc.perform(post("/members/{id}/membership/unfreeze", member.getId()).with(csrf()))
                .andExpect(redirectedUrl("/members/" + member.getId()))
                .andExpect(flash().attribute("successMessage", containsString("Membership unfrozen")));
        assertThat(members.findById(member.getId()).orElseThrow().getMembership().isFrozen()).isFalse();
    }

    // ---------- schedule ----------

    @Test
    @WithUserDetails("reception")
    void schedule_asReceptionist_showsCreateAndCancelControls() throws Exception {
        mvc.perform(get("/schedule"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("New session")))
                .andExpect(content().string(containsString(">Cancel</button>")))
                .andExpect(content().string(containsString("Marco Lee")));
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void schedule_asCoach_isReadOnly() throws Exception {
        mvc.perform(get("/schedule"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Details</a>")))
                .andExpect(content().string(not(containsString("New session"))))
                .andExpect(content().string(not(containsString(">Cancel</button>"))));
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void newSessionForm_asCoach_isForbidden() throws Exception {
        mvc.perform(get("/schedule/new"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/access-denied"));
    }

    @Test
    @WithUserDetails("reception")
    void createSession_invalidInput_showsFieldErrors() throws Exception {
        mvc.perform(post("/schedule").with(csrf())
                        .param("type", "").param("coachId", coachId(Specialty.HYROX).toString()).param("room", "")
                        .param("start", LocalDate.now().plusDays(5).atTime(9, 0).toString())
                        .param("durationMinutes", "60").param("capacity", "0"))
                .andExpect(status().isOk())
                .andExpect(view().name("schedule/form"))
                .andExpect(content().string(containsString("must be greater than or equal to 1")))
                .andExpect(content().string(containsString("must not be null")))
                .andExpect(content().string(containsString("must not be blank")));
    }

    @Test
    @WithUserDetails("reception")
    void createSession_roomAlreadyInUse_returnsToFormWithRedAlert() throws Exception {
        // Today 18:00-19:00 Room B is taken by the sample strength class
        mvc.perform(post("/schedule").with(csrf()).header("Referer", "http://localhost/schedule/new")
                        .param("type", "STRENGTH").param("coachId", coachId(Specialty.STRENGTH).toString())
                        .param("room", "Room B").param("start", LocalDate.now().atTime(18, 30).toString())
                        .param("durationMinutes", "60").param("capacity", "10"))
                .andExpect(redirectedUrl("/schedule/new"))
                .andExpect(flash().attribute("errorMessage", containsString("Room B is already in use")))
                .andExpect(result -> assertThat(result.getFlashMap().get("form"))
                        .isInstanceOfSatisfying(CreateSessionRequest.class, form -> {
                            assertThat(form.room()).isEqualTo("Room B");
                            assertThat(form.capacity()).isEqualTo(10);
                        }));
    }

    @Test
    @WithUserDetails("reception")
    void newSessionForm_afterBusinessError_keepsTypedValues() throws Exception {
        CreateSessionRequest typed = new CreateSessionRequest(Specialty.STRENGTH, coachId(Specialty.STRENGTH),
                "Room B", LocalDate.now().atTime(18, 30), 75, 10);

        mvc.perform(get("/schedule/new").flashAttr("form", typed).flashAttr("errorMessage", "Room B is already in use"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Room B is already in use")))
                .andExpect(content().string(containsString("value=\"Room B\"")))
                .andExpect(content().string(containsString("value=\"75\"")))
                .andExpect(content().string(containsString("value=\"" + LocalDate.now() + "T18:30:00\"")));
    }

    @Test
    @WithUserDetails("reception")
    void createThenCancelSession_showsGreenMessages() throws Exception {
        LocalDate day = LocalDate.now().plusDays(9);

        mvc.perform(post("/schedule").with(csrf())
                        .param("type", "HYROX").param("coachId", coachId(Specialty.HYROX).toString())
                        .param("room", "Room Pages").param("start", day.atTime(9, 0).toString())
                        .param("durationMinutes", "45").param("capacity", "8"))
                .andExpect(redirectedUrl("/schedule?week=" + day))
                .andExpect(flash().attribute("successMessage", containsString("HYROX class scheduled")));

        ClassSession created = sessions.findByStartBetweenOrderByStartAsc(day.atStartOfDay(), day.plusDays(1).atStartOfDay())
                .stream().filter(s -> s.getRoom().equals("Room Pages")).findFirst().orElseThrow();

        mvc.perform(post("/schedule/{id}/cancel", created.getId()).with(csrf()))
                .andExpect(redirectedUrl("/schedule?week=" + day))
                .andExpect(flash().attribute("successMessage", containsString("cancelled")));
    }

    @Test
    @WithUserDetails("hyroxcoach")
    void cancelSession_asCoach_isRejectedByServiceWith403Page() throws Exception {
        ClassSession any = scheduleService.sessionsInWeekOf(receptionId(), LocalDate.now().plusDays(1)).get(0);

        mvc.perform(post("/schedule/{id}/cancel", any.getId()).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Access denied")))
                .andExpect(content().string(containsString("not allowed")));
    }

    @Test
    @WithUserDetails("strengthcoach")
    void membersPage_asCoach_isForbidden() throws Exception {
        mvc.perform(get("/members")).andExpect(status().isForbidden());
    }
}
