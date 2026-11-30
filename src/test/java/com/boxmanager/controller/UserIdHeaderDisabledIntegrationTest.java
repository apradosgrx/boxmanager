package com.boxmanager.controller;

import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * With the default setting (header off) nobody can act as another user just by sending X-User-Id: the API
 * needs real credentials. The other tests turn the header on to keep their requests short.
 */
@SpringBootTest(properties = "boxmanager.api.allow-user-id-header=false")
@AutoConfigureMockMvc
class UserIdHeaderDisabledIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private PersonRepository people;

    @Test
    void headerAlone_cannotActAsTheAdmin() throws Exception {
        Long adminId = people.findByUsername("admin").orElseThrow().getId();

        mvc.perform(get("/api/users").header("X-User-Id", adminId))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("switched off")));
    }

    @Test
    void basicCredentials_stillWork() throws Exception {
        mvc.perform(get("/api/users").with(httpBasic("admin", "admin123"))).andExpect(status().isOk());
    }
}
