package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.BookingResponse;
import com.boxmanager.dto.ChangePasswordRequest;
import com.boxmanager.dto.InvoiceResponse;
import com.boxmanager.dto.MemberResponse;
import com.boxmanager.dto.MembershipResponse;
import com.boxmanager.dto.NotificationResponse;
import com.boxmanager.dto.PerformanceRecordResponse;
import com.boxmanager.dto.PlanResponse;
import com.boxmanager.dto.SessionResponse;
import com.boxmanager.dto.UpdateProfileRequest;
import com.boxmanager.exception.BookingNotFoundException;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Payment;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.CalendarFile;
import com.boxmanager.service.CancellationResult;
import com.boxmanager.service.InvoiceService;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.MembershipService;
import com.boxmanager.service.NotificationService;
import com.boxmanager.service.PerformanceService;
import com.boxmanager.service.PersonalBests;
import com.boxmanager.service.ScheduleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * The client's own pages ("/my/..."): home, schedule with booking, bookings, plan, invoices, results and
 * profile. A client is both the acting user and the member: the services check, as always, that a
 * client only sees and changes their own data.
 */
@Controller
@RequestMapping("/my")
public class ClientPortalWebController {

    /** Same window as BookingService: a cancellation closer than this to the start is "late" and costs a fee. */
    private static final long LATE_CANCEL_HOURS = 12;
    private static final Set<BookingStatus> ACTIVE = EnumSet.of(BookingStatus.BOOKED, BookingStatus.WAITLISTED);
    private static final String PROFILE_FORM = "profileForm";
    private static final String PASSWORD_FORM = "passwordForm";

    private final ScheduleService scheduleService;
    private final BookingService bookingService;
    private final MemberService memberService;
    private final MembershipService membershipService;
    private final InvoiceService invoiceService;
    private final PerformanceService performanceService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final BigDecimal lateCancelFee;

    public ClientPortalWebController(ScheduleService scheduleService, BookingService bookingService,
                                     MemberService memberService, MembershipService membershipService,
                                     InvoiceService invoiceService, PerformanceService performanceService,
                                     NotificationService notificationService, Clock clock, @Value("${boxmanager.late-cancel-fee:5.00}") BigDecimal lateCancelFee) {
        this.scheduleService = scheduleService;
        this.bookingService = bookingService;
        this.memberService = memberService;
        this.membershipService = membershipService;
        this.invoiceService = invoiceService;
        this.performanceService = performanceService;
        this.notificationService = notificationService;
        this.clock = clock;
        this.lateCancelFee = lateCancelFee;
    }

    // ---------- home ----------

    @GetMapping("/home")
    public String home(@ActingUser Long actorId, Model model) {
        Member me = memberService.get(actorId, actorId);
        LocalDateTime now = LocalDateTime.now(clock);
        List<BookingResponse> upcoming = upcoming(actorId, now);
        List<Invoice> invoices = invoiceService.listForMember(actorId, me);
        model.addAttribute("me", MemberResponse.from(me));
        model.addAttribute("membership", me.getMembership() == null ? null : MembershipResponse.from(me.getMembership()));
        model.addAttribute("upcoming", upcoming.stream().limit(3).toList());
        model.addAttribute("upcomingCount", upcoming.size());
        model.addAttribute("openBalance", openBalance(invoices));
        addBlock(model, me, invoices);
        return "my/home";
    }

    // ---------- schedule and booking ----------

    @GetMapping("/schedule")
    public String schedule(@ActingUser Long actorId,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week,
                           @RequestParam(required = false) Specialty type, Model model) {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate monday = (week == null ? today : week).with(DayOfWeek.MONDAY);
        Member me = memberService.get(actorId, actorId);

        Map<Long, BookingResponse> mine = new HashMap<>();
        for (BookingResponse booking : bookingService.listForMember(actorId, actorId).stream().map(BookingResponse::from).toList()) {
            if (ACTIVE.contains(booking.status())) {
                mine.put(booking.sessionId(), booking);
            }
        }
        List<SessionResponse> sessions = scheduleService.sessionsInWeekOf(actorId, monday).stream()
                .map(SessionResponse::from).filter(s -> type == null || s.type() == type).toList();
        List<ClientDay> days = IntStream.range(0, 7).mapToObj(monday::plusDays)
                .map(day -> new ClientDay(day, sessions.stream()
                        .filter(s -> s.start().toLocalDate().equals(day))
                        .map(s -> toClientSession(s, mine.get(s.id()), now)).toList()))
                .toList();

        model.addAttribute("days", days);
        model.addAttribute("monday", monday);
        model.addAttribute("sunday", monday.plusDays(6));
        model.addAttribute("today", today);
        model.addAttribute("type", type);
        model.addAttribute("types", Specialty.values());
        addBlock(model, me, invoiceService.listForMember(actorId, me));
        return "my/schedule";
    }

    private ClientSession toClientSession(SessionResponse s, BookingResponse booking, LocalDateTime now) {
        if (booking != null) {
            boolean waiting = booking.status() == BookingStatus.WAITLISTED;
            return new ClientSession(s, waiting ? ClientSession.State.WAITLISTED : ClientSession.State.BOOKED,
                    booking.id(), booking.waitlistPosition(), cancelQuestion(s, waiting, now));
        }
        if (s.status() != SessionStatus.SCHEDULED || !s.start().isAfter(now)) {
            return new ClientSession(s, ClientSession.State.CLOSED, null, null, null);
        }
        return new ClientSession(s, s.spotsLeft() > 0 ? ClientSession.State.OPEN : ClientSession.State.FULL,
                null, null, null);
    }

    /** The question asked before cancelling. A late cancellation says clearly that it costs the fee. */
    private String cancelQuestion(SessionResponse s, boolean waiting, LocalDateTime now) {
        if (waiting) {
            return "Leave the waitlist for the " + s.type() + " class on " + WebFormat.when(s.start()) + "?";
        }
        if (Duration.between(now, s.start()).toHours() < LATE_CANCEL_HOURS) {
            return "This class starts in less than " + LATE_CANCEL_HOURS + " hours. If you cancel now you keep the "
                    + "credit you used and a " + WebFormat.euros(lateCancelFee) + " late-cancellation fee is invoiced. "
                    + "Cancel anyway?";
        }
        return "Cancel the " + s.type() + " class on " + WebFormat.when(s.start()) + "? Your credit is refunded.";
    }

    /** Books the client into a class; when it is full the service puts them on the waitlist instead. */
    @PostMapping("/sessions/{sessionId}/book")
    public String book(@ActingUser Long actorId, @PathVariable Long sessionId, HttpServletRequest request,
                       RedirectAttributes redirect) {
        Booking booking = bookingService.bookClass(actorId, actorId, sessionId);
        if (booking.getStatus() == BookingStatus.WAITLISTED) {
            redirect.addFlashAttribute(SessionWebController.WARNING_MESSAGE, "The class is full: you are on the "
                    + "waitlist (position " + booking.getWaitlistPosition() + "). We will e-mail you if a spot opens up.");
        } else {
            redirect.addFlashAttribute("successMessage", "You are booked for the " + booking.getSession().getType()
                    + " class on " + WebFormat.when(booking.getSession().getStart()) + ".");
        }
        return backTo(request, "/my/schedule");
    }

    @PostMapping("/bookings/{bookingId}/cancel")
    public String cancel(@ActingUser Long actorId, @PathVariable Long bookingId, HttpServletRequest request,
                         RedirectAttributes redirect) {
        CancellationResult result = bookingService.cancelBooking(actorId, bookingId);
        StringBuilder message = new StringBuilder("Your booking was cancelled.");
        result.lateFeeInvoice().ifPresentOrElse(
                invoice -> message.append(" It was less than ").append(LATE_CANCEL_HOURS)
                        .append(" h before the start, so the credit is kept and a ")
                        .append(WebFormat.euros(invoice.getAmount())).append(" fee was invoiced."),
                () -> {
                    if (result.cancelled().getSession().getStatus() == SessionStatus.SCHEDULED) {
                        message.append(" Your credit was refunded where it applies.");
                    }
                });
        redirect.addFlashAttribute("successMessage", message.toString());
        return backTo(request, "/my/bookings");
    }

    // ---------- bookings ----------

    @GetMapping("/bookings")
    public String bookings(@ActingUser Long actorId, Model model) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<BookingResponse> all = bookingService.listForMember(actorId, actorId).stream()
                .map(BookingResponse::from).toList();
        List<BookingResponse> upcoming = upcoming(actorId, now);
        model.addAttribute("upcoming", upcoming);
        model.addAttribute("past", all.stream().filter(b -> !upcoming.contains(b))
                .sorted(Comparator.comparing(BookingResponse::sessionStart).reversed()).toList());
        model.addAttribute("lateCancelFee", WebFormat.euros(lateCancelFee));
        model.addAttribute("now", now);
        return "my/bookings";
    }

    /** Calendar file of one of my bookings (import it into Google/Apple/Outlook calendar). */
    @GetMapping(value = "/bookings/{bookingId}/calendar.ics", produces = "text/calendar")
    @ResponseBody
    public ResponseEntity<String> calendarOfBooking(@ActingUser Long actorId, @PathVariable Long bookingId) {
        List<Booking> mine = bookingService.listForMember(actorId, actorId).stream()
                .filter(b -> b.getId().equals(bookingId)).toList();
        if (mine.isEmpty()) {
            throw new BookingNotFoundException("Booking not found: " + bookingId);
        }
        return calendar(mine, "class.ics");
    }

    /** Calendar file with all my upcoming bookings: import it once to see every class in my calendar. */
    @GetMapping(value = "/bookings/calendar.ics", produces = "text/calendar")
    @ResponseBody
    public ResponseEntity<String> calendarOfUpcoming(@ActingUser Long actorId) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Booking> upcoming = bookingService.listForMember(actorId, actorId).stream()
                .filter(b -> ACTIVE.contains(b.getStatus()) && b.getSession().getStart().isAfter(now)).toList();
        return calendar(upcoming, "boxmanager-classes.ics");
    }

    private ResponseEntity<String> calendar(List<Booking> bookings, String fileName) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.parseMediaType("text/calendar;charset=UTF-8"))
                .body(CalendarFile.of(bookings, LocalDateTime.now(clock)));
    }

    // ---------- e-mails ----------

    /** The e-mails BoxManager sent to me (the same text that goes to my inbox). */
    @GetMapping("/emails")
    public String emails(@ActingUser Long actorId, Model model) {
        Member me = memberService.get(actorId, actorId);
        model.addAttribute("emails", notificationService.listFor(actorId, me).stream()
                .map(NotificationResponse::from).toList());
        return "my/emails";
    }

    // ---------- plan, invoices, results ----------

    /** Buys a plan: the plan starts today and its monthly price is invoiced (pay it in "My invoices"). */
    @PostMapping("/plan/{planId}/buy")
    public String buyPlan(@ActingUser Long actorId, @PathVariable Long planId, RedirectAttributes redirect) {
        Membership membership = membershipService.sellPlan(actorId, actorId, planId, null);
        redirect.addFlashAttribute("successMessage", "Your plan is " + membership.getPlan().getName()
                + ", valid until " + membership.getEndDate() + ". The invoice for "
                + WebFormat.euros(membership.getPlan().getMonthlyPrice()) + " is below: pay it now to keep booking.");
        return "redirect:/my/invoices";
    }

    /** Reasons offered when a client cancels (the gym learns why people leave). */
    private static final List<String> CANCEL_REASONS = List.of("Too expensive", "Moving away",
            "I do not have time", "Injury or health", "Not what I expected", "Other");

    /** Cancels the membership: it works until the end date and then does not renew. */
    @PostMapping("/plan/cancel")
    public String cancelMembership(@ActingUser Long actorId, @RequestParam(required = false) String reason,
                                   RedirectAttributes redirect) {
        Membership membership = membershipService.cancel(actorId, actorId, reason);
        redirect.addFlashAttribute("successMessage", "Your membership is cancelled. You can keep booking until "
                + membership.getEndDate() + ", and nothing more will be charged.");
        return "redirect:/my/plan";
    }

    @PostMapping("/plan/resume")
    public String resumeMembership(@ActingUser Long actorId, RedirectAttributes redirect) {
        membershipService.resume(actorId, actorId);
        redirect.addFlashAttribute("successMessage", "Welcome back! Your membership renews as usual.");
        return "redirect:/my/plan";
    }

    @PostMapping("/plan/freeze")
    public String freeze(@ActingUser Long actorId, RedirectAttributes redirect) {
        membershipService.freeze(actorId, actorId);
        redirect.addFlashAttribute("successMessage", "Your plan is frozen. You cannot book until you unfreeze it.");
        return "redirect:/my/plan";
    }

    @PostMapping("/plan/unfreeze")
    public String unfreeze(@ActingUser Long actorId, RedirectAttributes redirect) {
        membershipService.unfreeze(actorId, actorId);
        redirect.addFlashAttribute("successMessage", "Your plan is active again.");
        return "redirect:/my/plan";
    }

    /** Simulated card payment of the whole outstanding amount of one of my invoices. */
    @PostMapping("/invoices/{invoiceId}/pay")
    public String pay(@ActingUser Long actorId, @PathVariable Long invoiceId, RedirectAttributes redirect) {
        Payment payment = invoiceService.payOwnInvoice(actorId, invoiceId);
        redirect.addFlashAttribute("successMessage", "Payment of " + WebFormat.euros(payment.getAmount())
                + " received (demo payment). Thank you!");
        return "redirect:/my/invoices";
    }

    @GetMapping("/plan")
    public String plan(@ActingUser Long actorId, Model model) {
        Member me = memberService.get(actorId, actorId);
        Membership membership = me.getMembership();
        LocalDate today = LocalDate.now(clock);
        boolean expired = membership != null && membership.isExpiredOn(today);
        model.addAttribute("membership", membership == null ? null : MembershipResponse.from(membership));
        model.addAttribute("today", today);
        model.addAttribute("expired", expired);
        model.addAttribute("cancelReasons", CANCEL_REASONS);
        // A new plan can be bought when there is none, it ended, or its classes are used up.
        model.addAttribute("canBuy", membership == null || expired || !membership.hasQuotaLeft());
        addBlock(model, me, invoiceService.listForMember(actorId, me));
        model.addAttribute("plans", membershipService.listPlans(actorId).stream().map(PlanResponse::from).toList());
        return "my/plan";
    }

    @GetMapping("/invoices")
    public String invoices(@ActingUser Long actorId, Model model) {
        Member me = memberService.get(actorId, actorId);
        LocalDate today = LocalDate.now(clock);
        List<Invoice> invoices = invoiceService.listForMember(actorId, me);
        model.addAttribute("invoices", invoices.stream().map(i -> InvoiceResponse.from(i, today)).toList());
        model.addAttribute("openBalance", openBalance(invoices));
        return "my/invoices";
    }

    @GetMapping("/results")
    public String results(@ActingUser Long actorId, Model model) {
        List<PerformanceRecord> mine = performanceService.listForMember(actorId, actorId);
        PersonalBests bests = PersonalBests.of(mine);
        model.addAttribute("records", mine.stream().map(PerformanceRecordResponse::from).toList());
        model.addAttribute("bestHyrox", bests.bestHyrox() == null ? null : PerformanceRecordResponse.from(bests.bestHyrox()));
        model.addAttribute("bestLifts", bests.bestLifts().values().stream().map(PerformanceRecordResponse::from).toList());
        model.addAttribute("personalBestIds", bests.personalBestIds());
        return "my/results";
    }

    // ---------- waiver ----------

    @GetMapping("/waiver")
    public String waiver(@ActingUser Long actorId, Model model) {
        Member me = memberService.get(actorId, actorId);
        model.addAttribute("signed", me.hasSignedCurrentWaiver());
        model.addAttribute("signedAt", me.getWaiverSignedAt());
        model.addAttribute("signedChannel", me.getWaiverChannel());
        return "my/waiver";
    }

    @PostMapping("/waiver")
    public String acceptWaiver(@ActingUser Long actorId, @RequestParam(required = false) Boolean accept,
                               RedirectAttributes redirect) {
        if (!Boolean.TRUE.equals(accept)) {
            redirect.addFlashAttribute(WebExceptionHandler.ERROR_MESSAGE,
                    "Tick the box to confirm that you have read and accept the waiver.");
            return "redirect:/my/waiver";
        }
        memberService.acceptWaiver(actorId);
        redirect.addFlashAttribute("successMessage", "Thank you: the waiver is accepted. You can book classes now.");
        return "redirect:/my/schedule";
    }

    // ---------- profile ----------

    @GetMapping("/profile")
    public String profile(@ActingUser Long actorId, Model model) {
        Member me = memberService.get(actorId, actorId);
        profileModel(model, me);
        if (!model.containsAttribute(PROFILE_FORM)) {
            model.addAttribute(PROFILE_FORM, new UpdateProfileRequest(me.getFirstName(), me.getLastName(), me.getPhone(), me.isRemindersEnabled(), me.isShownOnLeaderboard()));
        }
        if (!model.containsAttribute(PASSWORD_FORM)) {
            model.addAttribute(PASSWORD_FORM, new ChangePasswordRequest("", "", ""));
        }
        return "my/profile";
    }

    @PostMapping("/profile")
    public String updateProfile(@ActingUser Long actorId,
                                @Valid @ModelAttribute(PROFILE_FORM) UpdateProfileRequest form, BindingResult result,
                                Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            profileModel(model, memberService.get(actorId, actorId));
            model.addAttribute(PASSWORD_FORM, new ChangePasswordRequest("", "", ""));
            return "my/profile";
        }
        memberService.updateOwnDetails(actorId, form.firstName(), form.lastName(), form.phone(), Boolean.TRUE.equals(form.remindersEnabled()),
                Boolean.TRUE.equals(form.showOnLeaderboard()));
        redirect.addFlashAttribute("successMessage", "Your details were saved.");
        return "redirect:/my/profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(@ActingUser Long actorId,
                                 @Valid @ModelAttribute(PASSWORD_FORM) ChangePasswordRequest form,
                                 BindingResult result, Model model, RedirectAttributes redirect) {
        if (!form.newPassword().equals(form.confirmPassword()) && !result.hasFieldErrors("confirmPassword")) {
            result.rejectValue("confirmPassword", "mismatch", "The two passwords are not the same");
        }
        if (!result.hasErrors()) {
            try {
                memberService.changePassword(actorId, form.currentPassword(), form.newPassword());
                redirect.addFlashAttribute("successMessage", "Your password was changed.");
                return "redirect:/my/profile";
            } catch (InvalidRequestException e) {
                result.rejectValue("currentPassword", "wrong", e.getMessage());
            }
        }
        Member me = memberService.get(actorId, actorId);
        profileModel(model, me);
        model.addAttribute(PROFILE_FORM, new UpdateProfileRequest(me.getFirstName(), me.getLastName(), me.getPhone(), me.isRemindersEnabled(), me.isShownOnLeaderboard()));
        return "my/profile"; // keep the bound password form, so its errors are shown (Thymeleaf never prints passwords)
    }

    private static void profileModel(Model model, Member me) {
        model.addAttribute("me", MemberResponse.from(me));
    }

    // ---------- helpers ----------

    /** The client's bookings that still lie ahead (booked or waitlisted), soonest first. */
    private List<BookingResponse> upcoming(Long actorId, LocalDateTime now) {
        return bookingService.listForMember(actorId, actorId).stream().map(BookingResponse::from)
                .filter(b -> ACTIVE.contains(b.status()) && b.sessionStart().isAfter(now))
                .sorted(Comparator.comparing(BookingResponse::sessionStart)).toList();
    }

    private static BigDecimal openBalance(List<Invoice> invoices) {
        return invoices.stream().map(Invoice::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Puts on the page why the client cannot book (or nothing), and where the button next to the message goes:
     * the waiver page when that is what is missing, otherwise the plan page.
     */
    private void addBlock(Model model, Member me, List<Invoice> invoices) {
        model.addAttribute("blockReason", blockReason(me, invoices));
        boolean needsWaiver = !me.hasSignedCurrentWaiver();
        model.addAttribute("blockLink", needsWaiver ? "/my/waiver" : "/my/plan");
        model.addAttribute("blockLabel", needsWaiver ? "Sign the waiver" : "See plans");
    }

    /** Why this client cannot book right now, or null when they can. The service checks the same things. */
    private String blockReason(Member me, List<Invoice> invoices) {
        if (!me.hasSignedCurrentWaiver()) {
            return "Before your first class you need to accept the liability waiver and the data-protection notice.";
        }
        Membership membership = me.getMembership();
        if (membership == null) {
            return "You have no plan yet. Choose a plan to start booking classes.";
        }
        if (membership.isExpiredOn(LocalDate.now(clock))) {
            return "Your plan ended on " + membership.getEndDate() + ". Renew it to keep booking classes.";
        }
        if (membership.isFrozen()) {
            return "Your plan is frozen. Unfreeze it in My plan to book classes.";
        }
        if (!membership.hasQuotaLeft()) {
            return "You have no class credits left. Choose a new plan to keep booking.";
        }
        if (Invoice.anyOverdue(invoices, LocalDate.now(clock))) {
            return "You have an overdue invoice. Pay it to book again.";
        }
        return null;
    }

    /** Back to the page the form was sent from (same site only), or to {@code fallback}. */
    private static String backTo(HttpServletRequest request, String fallback) {
        return "redirect:" + WebExceptionHandler.sameSiteReferer(request).orElse(fallback);
    }
}
