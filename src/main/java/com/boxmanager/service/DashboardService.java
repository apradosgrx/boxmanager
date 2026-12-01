package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Member;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.MemberRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final MemberRepository members;
    private final ClassSessionRepository sessions;
    private final BookingRepository bookings;
    private final InvoiceService invoiceService;
    private final AccessControl access;
    private final Clock clock;

    public DashboardService(MemberRepository members, ClassSessionRepository sessions, BookingRepository bookings,
                            InvoiceService invoiceService, AccessControl access, Clock clock) {
        this.members = members;
        this.sessions = sessions;
        this.bookings = bookings;
        this.invoiceService = invoiceService;
        this.access = access;
        this.clock = clock;
    }

    public DashboardSummary summary(Long actorId) {
        access.requireStaff(actorId); // totals of the whole gym: not for clients
        LocalDate today = LocalDate.now(clock);
        List<ClassSession> todaySessions = sessions.findByStartBetweenOrderByStartAsc(
                today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        List<Booking> waiting = bookings.findByStatusIn(EnumSet.of(BookingStatus.WAITLISTED)).stream()
                .filter(b -> b.getSession().getStatus() == SessionStatus.SCHEDULED)
                .toList();
        long activeWaitlists = waiting.stream().map(b -> b.getSession().getId()).distinct().count();
        long plansEndingSoon = members.findAll().stream().map(Member::getMembership)
                .filter(m -> m != null && !m.isExpiredOn(today) && !m.getEndDate().isAfter(today.plusDays(7))).count();
        long cancellingMembers = members.findAll().stream().map(Member::getMembership)
                .filter(m -> m != null && m.isCancelled() && !m.isExpiredOn(today)).count();
        return new DashboardSummary(members.count(), todaySessions, activeWaitlists, waiting.size(),
                invoiceService.outstandingTotal(), invoiceService.paidBetween(today.withDayOfMonth(1), today),
                invoiceService.overdueCount(), plansEndingSoon, cancellingMembers);
    }
}
