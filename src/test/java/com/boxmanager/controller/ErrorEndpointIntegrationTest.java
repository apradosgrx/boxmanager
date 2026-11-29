package com.boxmanager.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs a real server so Spring Boot's /error dispatch happens (MockMvc skips it).
 * Unknown URLs must still answer in the {timestamp, status, error, message, path} format.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorEndpointIntegrationTest {

    @Autowired private TestRestTemplate rest;

    @Test
    @SuppressWarnings("rawtypes")
    void unknownApiUrl_returns404InErrorFormatWithoutStackTrace() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-User-Id", "1");
        headers.set(HttpHeaders.ACCEPT, "application/json");

        ResponseEntity<Map> response = rest.exchange("/api/does-not-exist", HttpMethod.GET,
                new HttpEntity<>(headers), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsKeys("timestamp", "status", "error", "message", "path");
        assertThat(response.getBody()).doesNotContainKeys("trace", "exception");
        assertThat(response.getBody().get("path")).isEqualTo("/api/does-not-exist");
    }
}
