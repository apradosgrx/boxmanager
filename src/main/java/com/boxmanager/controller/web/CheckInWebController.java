package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.SessionResponse;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.InvoiceService;
import com.boxmanager.service.ScheduleService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The front desk's page for today: every class of the day with its booked clients and a "Check in" button.
 * Next to each client it warns about anything the receptionist should know at the door.
 */
@Controller
@RequestMapping("/checkin")
public class CheckInWebController {

    private static final Set<BookingStatus> ROSTER =
            EnumSet.of(BookingStatus.BOOKED, BookingStatus.ATTENDED, BookingStatus.NO_SHOW);

    private final ScheduleService scheduleService;
    private final BookingService bookingService;
    private final InvoiceService invoiceService;
    private final Clock clock;

    public CheckInWebController(ScheduleService scheduleService, BookingService bookingService,
                                InvoiceService invoiceService, Clock clock) {
        this.scheduleService = scheduleService;
        this.bookingService = bookingService;
        this.invoiceService = invoiceService;
        this.clock = clock;
    }

    @GetMapping
    public String today(@ActingUser Long actorId, Model model) {
        LocalDate today = LocalDate.now(clock);
        List<CheckInSession> sessions = scheduleService.sessionsBetween(actorId, today, today).stream()
                .map(s -> toView(actorId, s, today)).toList();
        model.addAttribute("sessions", sessions);
        model.addAttribute("today", today);
        return "checkin/today";
    }

    @PostMapping("/bookings/{bookingId}")
    public String checkIn(@ActingUser Long actorId, @PathVariable Long bookingId, RedirectAttributes redirect) {
        Booking booking = bookingService.checkIn(actorId, bookingId);
        redirect.addFlashAttribute("successMessage", booking.getMember().getFullName() + " is checked in for the "
                + booking.getSession().getType() + " class at " + booking.getSession().getStart().toLocalTime() + ".");
        return "redirect:/checkin";
    }

    private CheckInSession toView(Long actorId, com.boxmanager.model.ClassSession session, LocalDate today) {
        List<Booking> bookings = bookingService.listForSession(actorId, session.getId()).stream()
                .filter(b -> ROSTER.contains(b.getStatus()))
                .sorted(Comparator.comparing(b -> b.getMember().getLastName())).toList();
        List<CheckInRow> rows = bookings.stream().map(b -> new CheckInRow(b.getId(), b.getMember().getFullName(),
                b.getMember().getMemberCode(), b.getStatus(), warningFor(actorId, b.getMember(), today))).toList();
        long arrived = bookings.stream().filter(b -> b.getStatus() == BookingStatus.ATTENDED).count();
        return new CheckInSession(SessionResponse.from(session), rows, arrived, bookings.size());
    }

    /** Anything the front desk should know about this client at the door, or null. */
    private String warningFor(Long actorId, Member member, LocalDate today) {
        Membership plan = member.getMembership();
        if (plan == null) {
            return "No plan";
        }
        if (plan.isExpiredOn(today)) {
            return "Plan ended on " + plan.getEndDate();
        }
        if (plan.isFrozen()) {
            return "Plan is frozen";
        }
        if (invoiceService.hasOverdueInvoice(member)) {
            return "Overdue invoice";
        }
        if (!member.hasSignedCurrentWaiver()) {
            return "Waiver missing";
        }
        return null;
    }
}
