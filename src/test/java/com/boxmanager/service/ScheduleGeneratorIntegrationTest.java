package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.web.servlet.MockMvc;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The weekly timetable generator. It has its own Spring context (the extra property) and so its own database:
 * it adds many classes, which other tests must not see.
 */
@SpringBootTest(properties = "boxmanager.test.context=schedule-generator")
@AutoConfigureMockMvc
class ScheduleGeneratorIntegrationTest {

    @Autowired private ScheduleGeneratorService generator;
    @Autowired private ClassSessionRepository sessions;
    @Autowired private PersonRepository people;
    @Autowired private MockMvc mvc;

    private Long receptionId() {
        return people.findByUsername("reception").orElseThrow().getId();
    }

    private List<ClassSession> classesOn(LocalDate day) {
        return sessions.findByStartBetweenOrderByStartAsc(day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }

    private static LocalDate nextAtLeast(int daysAhead, DayOfWeek weekday) {
        LocalDate day = LocalDate.now().plusDays(daysAhead);
        while (day.getDayOfWeek() != weekday) {
            day = day.plusDays(1);
        }
        return day;
    }

    private static long count(List<ClassSession> day, Specialty type) {
        return day.stream().filter(s -> s.getType() == type).count();
    }

    @Test
    void generate_givesAWeekdayFiveHyroxAndFiveStrengthClassesSharedBetweenCoaches() {
        generator.generate(receptionId(), 3);

        List<ClassSession> wednesday = classesOn(nextAtLeast(8, DayOfWeek.WEDNESDAY));
        assertThat(count(wednesday, Specialty.HYROX)).isEqualTo(5);
        assertThat(count(wednesday, Specialty.STRENGTH)).isEqualTo(5);
        for (Specialty type : Specialty.values()) {
            assertThat(wednesday.stream().filter(s -> s.getType() == type)
                    .map(s -> s.getCoach().getFullName()).collect(Collectors.toSet()))
                    .as("coaches teaching %s", type).hasSizeGreaterThanOrEqualTo(2);
        }
        assertThat(wednesday).allSatisfy(s -> {
            assertThat(s.getStatus()).isEqualTo(SessionStatus.SCHEDULED);
            assertThat(s.getCapacity()).isGreaterThanOrEqualTo(10);
            assertThat(s.getCoach().canTeach(s.getType())).isTrue();
        });
    }

    @Test
    void generate_weekendHasFewerClasses() {
        generator.generate(receptionId(), 3);

        List<ClassSession> saturday = classesOn(nextAtLeast(8, DayOfWeek.SATURDAY));
        List<ClassSession> sunday = classesOn(nextAtLeast(8, DayOfWeek.SUNDAY));
        assertThat(count(saturday, Specialty.HYROX)).isEqualTo(2);
        assertThat(count(saturday, Specialty.STRENGTH)).isEqualTo(2);
        assertThat(count(sunday, Specialty.HYROX)).isEqualTo(1);
        assertThat(count(sunday, Specialty.STRENGTH)).isEqualTo(1);
    }

    @Test
    void generate_twice_addsNothingTheSecondTime() {
        generator.generate(receptionId(), 2);
        long before = sessions.count();

        int again = generator.generate(receptionId(), 2);

        assertThat(again).isZero();
        assertThat(sessions.count()).isEqualTo(before);
    }

    @Test
    void generate_neverCreatesAClassInThePast() {
        generator.generate(receptionId(), 1);

        assertThat(sessions.findAll()).allSatisfy(s ->
                assertThat(s.getStart()).isAfter(java.time.LocalDateTime.now().minusDays(4))); // sample past classes only
    }

    @Test
    void generate_keepsTheSampleClassesAndSkipsSlotsTheyAlreadyCover() {
        // The sample data has a HYROX class tomorrow at 07:00; the 07:00 slot must not be duplicated.
        generator.generate(receptionId(), 1);

        LocalDate tomorrow = LocalDate.now().plusDays(1);
        long sevenAm = classesOn(tomorrow).stream().filter(s -> s.getType() == Specialty.HYROX
                && s.getStart().toLocalTime().equals(java.time.LocalTime.of(7, 0))).count();
        assertThat(sevenAm).isEqualTo(1);
    }

    @Test
    void generate_byAClientOrWithBadWeeks_isRefused() {
        Long laura = people.findByUsername("laura").orElseThrow().getId();
        Long reception = receptionId();

        assertThatThrownBy(() -> generator.generate(laura, 4)).isInstanceOf(UnauthorizedActionException.class);
        assertThatThrownBy(() -> generator.generate(reception, 0)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> generator.generate(reception, 99)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @WithUserDetails("reception")
    void generateButton_asReceptionist_redirectsWithAMessage() throws Exception {
        mvc.perform(post("/schedule/generate").with(csrf()).param("weeks", "2"))
                .andExpect(redirectedUrl("/schedule"))
                .andExpect(flash().attribute("successMessage", containsString("2 weeks")));
    }

    @Test
    @WithUserDetails("laura")
    void generateButton_asClient_isForbidden() throws Exception {
        mvc.perform(post("/schedule/generate").with(csrf())).andExpect(status().isForbidden());
    }
}
