package com.boxmanager.controller;

import com.boxmanager.config.SecurityConfig;
import com.boxmanager.exception.OverdueBalanceException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.Specialty;
import com.boxmanager.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Checks the REST error contract {timestamp, status, error, message, path} through one controller. */
@WebMvcTest(BookingController.class)
@Import(SecurityConfig.class)
class BookingControllerWebTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 15, 8, 0);

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW.atZone(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        }
    }

    @Autowired private MockMvc mvc;
    @MockitoBean private BookingService bookingService;

    private static final String VALID_BODY = "{\"memberId\": 1, \"sessionId\": 2}";

    @Test
    void book_fullSession_returns201WithWaitlistMessage() throws Exception {
        Coach coach = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);
        ClassSession session = new ClassSession(Specialty.HYROX, coach, "Room A", NOW.plusDays(1), 60, 1);
        Member member = new Member("Luis", "Diaz", "luis@boxmanager.test", null);
        when(bookingService.bookClass(10L, 1L, 2L)).thenReturn(Booking.waitlisted(member, session, 2, NOW));

        mvc.perform(post("/api/bookings").header("X-User-Id", "10")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.message").value("Session is full: member added to the waitlist (position 2)"));
    }

    @Test
    void book_missingField_returns400NamingTheField() throws Exception {
        mvc.perform(post("/api/bookings").header("X-User-Id", "10")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sessionId\": 2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message", containsString("memberId")))
                .andExpect(jsonPath("$.fieldErrors.memberId").exists())
                .andExpect(jsonPath("$.path").value("/api/bookings"));
    }

    @Test
    void book_overdueInvoice_returns422WithMessageAndNoStackTrace() throws Exception {
        when(bookingService.bookClass(any(), any(), any()))
                .thenThrow(new OverdueBalanceException("Olga Test has an overdue invoice"));

        mvc.perform(post("/api/bookings").header("X-User-Id", "10")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("Olga Test has an overdue invoice"))
                .andExpect(jsonPath("$.path").value("/api/bookings"))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void book_withoutUserHeader_returns403() throws Exception {
        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Missing X-User-Id header or HTTP Basic credentials"));
    }

    @Test
    void book_malformedJson_returns400InSameFormat() throws Exception {
        mvc.perform(post("/api/bookings").header("X-User-Id", "10")
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/bookings"));
    }

    @Test
    void book_unexpectedError_returns500WithGenericMessage() throws Exception {
        when(bookingService.bookClass(any(), any(), any())).thenThrow(new IllegalStateException("db exploded"));

        mvc.perform(post("/api/bookings").header("X-User-Id", "10")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }
}
