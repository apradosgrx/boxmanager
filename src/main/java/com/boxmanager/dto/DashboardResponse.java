package com.boxmanager.dto;

import com.boxmanager.service.DashboardSummary;

import java.math.BigDecimal;
import java.util.List;

public record DashboardResponse(long memberCount, int todaySessionCount, long activeWaitlists,
                                long waitlistedMembers, BigDecimal outstandingTotal,
                                List<SessionResponse> todaySessions) {

    public static DashboardResponse from(DashboardSummary s) {
        return new DashboardResponse(s.memberCount(), s.todaySessions().size(), s.activeWaitlists(),
                s.waitlistedMembers(), s.outstandingTotal(),
                s.todaySessions().stream().map(SessionResponse::from).toList());
    }
}
