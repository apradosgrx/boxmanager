package com.boxmanager.service;

import com.boxmanager.model.ClassSession;

import java.math.BigDecimal;
import java.util.List;

/**
 * Numbers for the dashboard. {@code activeWaitlists} counts scheduled sessions that have at least
 * one waitlisted member; {@code waitlistedMembers} counts the people waiting. {@code paidThisMonth} is the money
 * received since the 1st; {@code plansEndingSoon} counts plans that end within a week.
 */
public record DashboardSummary(long memberCount, List<ClassSession> todaySessions, long activeWaitlists,
                               long waitlistedMembers, BigDecimal outstandingTotal, BigDecimal paidThisMonth,
                               long overdueInvoices, long plansEndingSoon, long cancellingMembers) {
}
