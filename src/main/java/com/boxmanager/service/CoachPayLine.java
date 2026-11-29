package com.boxmanager.service;

import com.boxmanager.model.ClassSession;

import java.math.BigDecimal;

/** One row of a coach pay report. Ineligible sessions have amount 0 and a reason. */
public record CoachPayLine(ClassSession session, boolean eligible, String reason, BigDecimal amount) {
}
