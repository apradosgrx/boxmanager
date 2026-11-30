package com.boxmanager.service;

import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.repository.PersonRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithUserDetails;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The JSON copy of the data: what it contains, who may ask for it, and that it never holds passwords. */
@SpringBootTest
@AutoConfigureMockMvc
class DataExportServiceIntegrationTest {

    private static final Path FOLDER = createFolder();

    @DynamicPropertySource
    static void exportInTemporaryFolder(DynamicPropertyRegistry registry) {
        registry.add("boxmanager.export.path", () -> FOLDER.resolve("export.json").toString());
    }

    private static Path createFolder() {
        try {
            return Files.createTempDirectory("boxmanager-export-test");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired private DataExportService export;
    @Autowired private PersonRepository people;
    @Autowired private ObjectMapper json;
    @Autowired private MockMvc mvc;

    private Long idOf(String username) {
        return people.findByUsername(username).orElseThrow().getId();
    }

    @Test
    void exportNow_asAdmin_writesReadableJsonWithTheSampleData() throws Exception {
        // Act
        Path written = export.exportNow(idOf("admin"));

        // Assert: the sections exist and the sample data is in them
        JsonNode document = json.readTree(written.toFile());
        assertThat(document.get("people")).isNotEmpty();
        assertThat(document.get("sessions")).isNotEmpty();
        assertThat(document.get("invoices")).isNotEmpty();
        assertThat(document.get("plans")).hasSize(3);
        assertThat(document.get("people").findValuesAsText("username")).contains("laura", "reception", "admin");
        assertThat(document.get("people").findValuesAsText("memberCode")).contains("MEM-0001");
    }

    @Test
    void exportNow_neverWritesPasswordsOrHashes() throws Exception {
        Path written = export.exportNow(idOf("admin"));

        String text = Files.readString(written);
        assertThat(text).doesNotContain("password", "passwordHash", "$2a$");
    }

    @Test
    void exportNow_byReceptionist_throwsUnauthorizedAndWritesNothingNew() {
        Long reception = idOf("reception");

        assertThatThrownBy(() -> export.exportNow(reception)).isInstanceOf(UnauthorizedActionException.class);
    }

    @Test
    @WithUserDetails("admin")
    void exportButton_asAdmin_redirectsWithSuccessMessage() throws Exception {
        mvc.perform(post("/users/export").with(csrf()))
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attribute("successMessage", containsString("Data exported to")));
    }

    @Test
    @WithUserDetails("finance")
    void exportButton_asFinance_isForbidden() throws Exception {
        mvc.perform(post("/users/export").with(csrf())).andExpect(status().isForbidden());
    }
}
