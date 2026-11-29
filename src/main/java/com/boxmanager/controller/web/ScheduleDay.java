package com.boxmanager.controller.web;

import com.boxmanager.dto.SessionResponse;

import java.time.LocalDate;
import java.util.List;

/** One column of the weekly schedule: a date and its sessions in start order. */
public record ScheduleDay(LocalDate date, List<SessionResponse> sessions) {
}
