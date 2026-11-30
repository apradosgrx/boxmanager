package com.boxmanager.controller;

import com.boxmanager.TestPeople;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Boots the whole application on H2 and calls a few endpoints end to end. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiSmokeIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private PersonRepository users;

    @Test
    void openApi_documentsTheActingUserHeader() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("X-User-Id")))
                .andExpect(content().string(containsString("/api/bookings")));
    }

    @Test
    void registerMember_asReceptionist_returns201WithMemberCode() throws Exception {
        Person receptionist = users.save(TestPeople.of(Role.RECEPTIONIST, "smoke-reception"));

        mvc.perform(post("/api/members").header("X-User-Id", receptionist.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Eva\",\"lastName\":\"Park\",\"email\":\"eva@boxmanager.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCode", matchesPattern("MEM-\\d{4}")))
                .andExpect(jsonPath("$.fullName").value("Eva Park"));
    }

    @Test
    void registerMember_invalidEmail_returns400WithFieldError() throws Exception {
        Person receptionist = users.save(TestPeople.of(Role.RECEPTIONIST, "smoke-reception-2"));

        mvc.perform(post("/api/members").header("X-User-Id", receptionist.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Eva\",\"lastName\":\"Park\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").exists());
    }

    @Test
    void auditLog_asReceptionist_returns403() throws Exception {
        Person receptionist = users.save(TestPeople.of(Role.RECEPTIONIST, "smoke-reception-3"));

        mvc.perform(get("/api/audit").header("X-User-Id", receptionist.getId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }
}
