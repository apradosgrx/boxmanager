package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.dto.BookingRequest;
import com.boxmanager.dto.BookingResponse;
import com.boxmanager.dto.MemberResponse;
import com.boxmanager.dto.SessionResponse;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.service.AccessControl;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.CancellationResult;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Session detail page: capacity bar, booked list, waitlist in order, and the actions each role may
 * use. RECEPTIONIST books and cancels; the coach of the class type marks attended / no-show and
 * confirms attendance. Every action goes through BookingService, which checks the role again.
 */
@Controller
@RequestMapping("/sessions/{sessionId}")
public class SessionWebController {

    static final String WARNING_MESSAGE = "warningMessage";
    private static final Set<BookingStatus> ROSTER =
            EnumSet.of(BookingStatus.BOOKED, BookingStatus.ATTENDED, BookingStatus.NO_SHOW);
    private static final Set<BookingStatus> ACTIVE = EnumSet.of(BookingStatus.BOOKED, BookingStatus.WAITLISTED);

    private final ScheduleService scheduleService;
    private final BookingService bookingService;
    private final MemberService memberService;
    private final BigDecimal lateCancelFee;
    private final int waitlistCap;

    public SessionWebController(ScheduleService scheduleService, BookingService bookingService,
                                MemberService memberService,
                                @Value("${boxmanager.late-cancel-fee:5.00}") BigDecimal lateCancelFee,
                                @Value("${boxmanager.waitlist-cap:5}") int waitlistCap) {
        this.scheduleService = scheduleService;
        this.bookingService = bookingService;
        this.memberService = memberService;
        this.lateCancelFee = lateCancelFee;
        this.waitlistCap = waitlistCap;
    }

    @GetMapping
    public String detail(@ActingUser Long actorId, @AuthenticationPrincipal BoxManagerUserDetails user,
                         @PathVariable Long sessionId, Model model) {
        SessionResponse session = SessionResponse.from(scheduleService.get(actorId, sessionId));
        List<BookingResponse> bookings = bookingService.listForSession(actorId, sessionId).stream()
                .map(BookingResponse::from).toList();

        boolean open = session.status() == SessionStatus.SCHEDULED;
        boolean receptionist = user.getRole() == Role.RECEPTIONIST;
        boolean coachOfThisClass = AccessControl.coachSpecialty(user.getRole())
                .filter(specialty -> specialty == session.type()).isPresent();

        model.addAttribute("classSession", session); // not "session": Thymeleaf reserves ${session} for the HTTP session
        model.addAttribute("roster", bookings.stream().filter(b -> ROSTER.contains(b.status()))
                .sorted(Comparator.comparing(BookingResponse::bookedAt)).toList());
        model.addAttribute("waitlist", bookings.stream().filter(b -> b.status() == BookingStatus.WAITLISTED)
                .sorted(Comparator.comparing(BookingResponse::waitlistPosition)).toList());
        model.addAttribute("cancelled", bookings.stream().filter(b -> b.status() == BookingStatus.CANCELLED).toList());
        model.addAttribute("waitlistCap", waitlistCap);
        model.addAttribute("lateCancelFee", WebFormat.euros(lateCancelFee));
        model.addAttribute("canBook", receptionist && open);
        model.addAttribute("canCancel", receptionist && open);
        model.addAttribute("canMarkAttendance", coachOfThisClass
                && session.status() != SessionStatus.CANCELLED && !session.attendanceConfirmed());
        model.addAttribute("isOtherCoach", !coachOfThisClass && AccessControl.coachSpecialty(user.getRole()).isPresent());

        if (receptionist && open) {
            Set<Long> alreadyIn = bookings.stream().filter(b -> ACTIVE.contains(b.status()))
                    .map(BookingResponse::memberId).collect(Collectors.toSet());
            model.addAttribute("bookableMembers", memberService.search(actorId, null).stream()
                    .filter(m -> !alreadyIn.contains(m.getId())).map(MemberResponse::from).toList());
            WebForms.formOrDefault(model, BookingRequest.class, () -> new BookingRequest(null, sessionId));
        }
        return "sessions/detail";
    }

    /** Books a member; when the class is full the service puts them on the waitlist instead. */
    @PostMapping("/book")
    public String book(@ActingUser Long actorId, @PathVariable Long sessionId,
                       @Valid @ModelAttribute(WebForms.FORM) BookingRequest form, BindingResult result,
                       RedirectAttributes redirect) {
        if (result.hasFieldErrors("memberId")) {
            redirect.addFlashAttribute(WebExceptionHandler.ERROR_MESSAGE, "Choose the member to book.");
            return redirectTo(sessionId);
        }
        Booking booking = bookingService.bookClass(actorId, form.memberId(), sessionId);
        ClassSession session = booking.getSession();
        String name = booking.getMember().getFullName();
        if (booking.getStatus() == BookingStatus.WAITLISTED) {
            redirect.addFlashAttribute(WARNING_MESSAGE, "Session is full: " + name
                    + " was added to the waitlist (position " + booking.getWaitlistPosition() + ").");
        } else {
            redirect.addFlashAttribute("successMessage", name + " is booked (" + session.getBookedCount() + "/"
                    + session.getCapacity() + ")" + (session.isFull() ? ": the class is now full." : "."));
        }
        return redirectTo(sessionId);
    }

    /** Cancels a booking or removes someone from the waitlist; may promote the next waitlisted member. */
    @PostMapping("/bookings/{bookingId}/cancel")
    public String cancel(@ActingUser Long actorId, @PathVariable Long sessionId, @PathVariable Long bookingId,
                         RedirectAttributes redirect) {
        CancellationResult result = bookingService.cancelBooking(actorId, bookingId);
        StringBuilder message = new StringBuilder("Booking for ")
                .append(result.cancelled().getMember().getFullName()).append(" cancelled.");
        result.lateFeeInvoice().ifPresent(invoice -> message.append(" Less than 12 h before the start: the credit is kept and a ")
                .append(WebFormat.euros(invoice.getAmount())).append(" late-cancellation fee was invoiced."));
        result.promoted().ifPresent(promoted -> message.append(" ").append(promoted.getMember().getFullName())
                .append(" was promoted from the waitlist and notified."));
        if (result.promoted().isEmpty() && freeSpotButWaitlistLeft(actorId, result.cancelled().getSession())) {
            message.append(" Nobody on the waitlist could take the free spot (no credits or an overdue invoice).");
        }
        redirect.addFlashAttribute("successMessage", message.toString());
        return redirectTo(result.cancelled().getSession().getId());
    }

    @PostMapping("/bookings/{bookingId}/attend")
    public String attend(@ActingUser Long actorId, @PathVariable Long sessionId, @PathVariable Long bookingId,
                         RedirectAttributes redirect) {
        Booking booking = bookingService.markAttended(actorId, bookingId);
        redirect.addFlashAttribute("successMessage", booking.getMember().getFullName() + " marked as attended.");
        return redirectTo(booking.getSession().getId());
    }

    @PostMapping("/bookings/{bookingId}/no-show")
    public String noShow(@ActingUser Long actorId, @PathVariable Long sessionId, @PathVariable Long bookingId,
                         RedirectAttributes redirect) {
        Booking booking = bookingService.markNoShow(actorId, bookingId);
        redirect.addFlashAttribute("successMessage", booking.getMember().getFullName()
                + " marked as no-show: the credit is kept and a " + WebFormat.euros(lateCancelFee) + " fee was invoiced.");
        return redirectTo(booking.getSession().getId());
    }

    /** Completes the session: members still BOOKED become no-shows, and the class counts for coach pay. */
    @PostMapping("/confirm-attendance")
    public String confirmAttendance(@ActingUser Long actorId, @PathVariable Long sessionId,
                                    RedirectAttributes redirect) {
        ClassSession session = bookingService.confirmAttendance(actorId, sessionId);
        redirect.addFlashAttribute("successMessage", "Attendance confirmed: " + session.getAttendedCount()
                + " attended. The session is completed and now counts for coach pay.");
        return redirectTo(sessionId);
    }

    /** True when a spot is free but people are still waiting: the service skipped all of them. */
    private boolean freeSpotButWaitlistLeft(Long actorId, ClassSession session) {
        return session.getStatus() == SessionStatus.SCHEDULED && session.getSpotsLeft() > 0
                && bookingService.listForSession(actorId, session.getId()).stream()
                .anyMatch(b -> b.getStatus() == BookingStatus.WAITLISTED);
    }

    private static String redirectTo(Long sessionId) {
        return "redirect:/sessions/" + sessionId;
    }
}
