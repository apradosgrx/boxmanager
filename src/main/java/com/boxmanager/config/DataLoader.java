package com.boxmanager.config;

import com.boxmanager.model.AppUser;
import com.boxmanager.model.AuditEntry;
import com.boxmanager.model.Booking;
import com.boxmanager.model.Budget;
import com.boxmanager.model.ClassPack;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.DropIn;
import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.MonthlyUnlimited;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.AuditEntryRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.BudgetRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Loads demo data at startup (in-memory H2, so it is fresh on every run). All dates are relative
 * to today. Turn it off with boxmanager.sample-data.enabled=false.
 *
 * <ul>
 *   <li>5 users, one per role (password = username + "123", stored as a BCrypt hash)</li>
 *   <li>2 coaches (HYROX, STRENGTH) and 3 plans (Unlimited, 10-Class Pack, Drop-In)</li>
 *   <li>4 members; Sofia (MEM-0003) has an overdue invoice</li>
 *   <li>today 18:00: strength class with 1 spot left; tomorrow 07:00: full HYROX class with a waitlist
 *       [Sofia (overdue, will be skipped), Pablo]</li>
 *   <li>past sessions: two completed with confirmed attendance, one completed but not confirmed,
 *       one cancelled (to show eligible and ineligible coach pay)</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(name = "boxmanager.sample-data.enabled", havingValue = "true", matchIfMissing = true)
public class DataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataLoader.class);
    static final String SYSTEM_USER = "system (sample data)";

    private final AppUserRepository users;
    private final CoachRepository coaches;
    private final MembershipPlanRepository plans;
    private final MemberRepository members;
    private final ClassSessionRepository sessions;
    private final BookingRepository bookings;
    private final InvoiceRepository invoices;
    private final PerformanceRecordRepository records;
    private final BudgetRepository budgets;
    private final AuditEntryRepository audit;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    private int invoiceSequence;

    public DataLoader(AppUserRepository users, CoachRepository coaches, MembershipPlanRepository plans,
                      MemberRepository members, ClassSessionRepository sessions, BookingRepository bookings,
                      InvoiceRepository invoices, PerformanceRecordRepository records, BudgetRepository budgets,
                      AuditEntryRepository audit, PasswordEncoder passwordEncoder, Clock clock) {
        this.users = users;
        this.coaches = coaches;
        this.plans = plans;
        this.members = members;
        this.sessions = sessions;
        this.bookings = bookings;
        this.invoices = invoices;
        this.records = records;
        this.budgets = budgets;
        this.audit = audit;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            log.info("Sample data already present; skipping the data loader");
            return;
        }
        LocalDate today = LocalDate.now(clock);

        List<AppUser> staff = createUsers();

        Coach ana = coaches.save(new Coach("Ana", "Ruiz", "ana.ruiz@boxmanager.test", "+34 600 100 001", Specialty.HYROX));
        Coach marco = coaches.save(new Coach("Marco", "Lee", "marco.lee@boxmanager.test", "+34 600 100 002", Specialty.STRENGTH));

        MembershipPlan unlimited = plans.save(new MonthlyUnlimited("Unlimited", new BigDecimal("90.00")));
        MembershipPlan tenPack = plans.save(new ClassPack("10-Class Pack", new BigDecimal("70.00"), 10));
        plans.save(new DropIn("Drop-In", new BigDecimal("15.00")));

        LocalDate start = today.minusDays(14);
        Member laura = member(1, "Laura", "Gomez", "laura.gomez@example.com", "+34 611 000 001", unlimited, start);
        Member diego = member(2, "Diego", "Martin", "diego.martin@example.com", "+34 611 000 002", tenPack, start);
        Member sofia = member(3, "Sofia", "Navarro", "sofia.navarro@example.com", "+34 611 000 003", unlimited, start);
        Member pablo = member(4, "Pablo", "Ortega", "pablo.ortega@example.com", "+34 611 000 004", tenPack, start);

        createInvoices(today, laura, diego, sofia, pablo);
        createSessions(today, ana, marco, laura, diego, sofia, pablo);
        createPerformanceRecords(today, ana, marco, laura, diego);
        createBudget(today);

        log.info("Sample data loaded: {} members, {} sessions, {} invoices", members.count(), sessions.count(),
                invoices.count());
        for (AppUser user : staff) {
            log.info("  X-User-Id {} = {} ({}), password '{}123'", user.getId(), user.getUsername(),
                    user.getRole(), user.getUsername());
        }
    }

    private List<AppUser> createUsers() {
        return List.of(
                user("reception", "Rita Reyes", Role.RECEPTIONIST),
                user("hyroxcoach", "Ana Ruiz", Role.HYROX_COACH),
                user("strengthcoach", "Marco Lee", Role.STRENGTH_COACH),
                user("finance", "Fiona Fischer", Role.FINANCE),
                user("admin", "Sam Admin", Role.SYS_ADMIN));
    }

    private AppUser user(String username, String displayName, Role role) {
        return users.save(new AppUser(username, displayName, role, passwordEncoder.encode(username + "123")));
    }

    private Member member(int sequence, String first, String last, String email, String phone,
                          MembershipPlan plan, LocalDate start) {
        Member member = new Member(first, last, email, phone);
        member.assignMemberCode(sequence);
        member.setMembership(new Membership(plan, start, start.plusMonths(1).minusDays(1)));
        return members.save(member);
    }

    private void createInvoices(LocalDate today, Member laura, Member diego, Member sofia, Member pablo) {
        Invoice lauraPlan = invoice(laura, "90.00", today.minusDays(14), "plan Unlimited");
        pay(lauraPlan, "90.00", today.minusDays(12));

        Invoice diegoPlan = invoice(diego, "70.00", today.minusDays(3), "plan 10-Class Pack");
        pay(diegoPlan, "40.00", today.minusDays(2));

        // Issued 30 days ago, due 16 days ago, never paid → overdue: Sofia cannot book.
        invoice(sofia, "90.00", today.minusDays(30), "plan Unlimited (previous month)");

        invoice(pablo, "70.00", today.minusDays(2), "plan 10-Class Pack");
    }

    private Invoice invoice(Member member, String amount, LocalDate issued, String reason) {
        invoiceSequence++;
        String code = String.format("INV-%05d", invoiceSequence);
        Invoice invoice = invoices.save(new Invoice(code, member, new BigDecimal(amount), issued, issued.plusDays(14)));
        audit.save(new AuditEntry(SYSTEM_USER, "INVOICE_CREATED", "Invoice " + code, null,
                amount + " EUR for " + member.getMemberCode() + " (" + reason + ")", issued.atTime(9, 0)));
        return invoice;
    }

    private void pay(Invoice invoice, String amount, LocalDate date) {
        String before = invoice.outstanding().toString();
        invoice.recordPayment(new BigDecimal(amount), date);
        audit.save(new AuditEntry(SYSTEM_USER, "PAYMENT_RECORDED", "Invoice " + invoice.getCode(),
                "outstanding " + before, "outstanding " + invoice.outstanding() + " (paid " + amount + ")",
                date.atTime(10, 0)));
    }

    private void createSessions(LocalDate today, Coach ana, Coach marco,
                                Member laura, Member diego, Member sofia, Member pablo) {
        // Three days ago: cancelled HYROX class (coach pay: "Session was cancelled").
        session(Specialty.HYROX, ana, "Room A", today.minusDays(3).atTime(12, 0), 12).cancel();

        // Two days ago: strength class, everyone attended, confirmed (eligible for pay, 4 attendees).
        ClassSession strengthPast = session(Specialty.STRENGTH, marco, "Room B", today.minusDays(2).atTime(18, 0), 10);
        for (Member member : List.of(laura, diego, sofia, pablo)) {
            book(member, strengthPast).markAttended();
        }
        strengthPast.markCompleted();
        strengthPast.confirmAttendance(4);

        // Yesterday 07:00: HYROX class, 2 attended, Pablo was a no-show (fee invoiced), confirmed.
        ClassSession hyroxPast = session(Specialty.HYROX, ana, "Room A", today.minusDays(1).atTime(7, 0), 12);
        book(laura, hyroxPast).markAttended();
        book(diego, hyroxPast).markAttended();
        book(pablo, hyroxPast).markNoShow();
        invoice(pablo, "5.00", today.minusDays(1), "no-show for session " + hyroxPast.getId());
        hyroxPast.markCompleted();
        hyroxPast.confirmAttendance(2);

        // Yesterday 18:00: completed but attendance NOT confirmed (coach pay: "Attendance is not confirmed").
        ClassSession unconfirmed = session(Specialty.STRENGTH, marco, "Room B", today.minusDays(1).atTime(18, 0), 10);
        book(laura, unconfirmed);
        book(diego, unconfirmed);
        unconfirmed.markCompleted();

        // Today 18:00: strength class with exactly ONE spot left (demo: book the last spot).
        ClassSession lastSpot = session(Specialty.STRENGTH, marco, "Room B", today.atTime(18, 0), 3);
        book(laura, lastSpot);
        book(diego, lastSpot);

        // Today 19:30: HYROX class with one booking (demo: reminders).
        book(pablo, session(Specialty.HYROX, ana, "Room A", today.atTime(19, 30), 12));

        // Tomorrow 07:00: FULL HYROX class with a waitlist. Sofia is first but has an overdue invoice,
        // so when a spot opens she is skipped and Pablo is promoted.
        ClassSession full = session(Specialty.HYROX, ana, "Room A", today.plusDays(1).atTime(7, 0), 2);
        book(laura, full);
        book(diego, full);
        LocalDateTime waitlistedAt = today.atTime(8, 0);
        bookings.save(Booking.waitlisted(sofia, full, 1, waitlistedAt));
        bookings.save(Booking.waitlisted(pablo, full, 2, waitlistedAt.plusMinutes(5)));

        // Tomorrow 18:00: empty strength class.
        session(Specialty.STRENGTH, marco, "Room B", today.plusDays(1).atTime(18, 0), 10);
    }

    private ClassSession session(Specialty type, Coach coach, String room, LocalDateTime start, int capacity) {
        return sessions.save(new ClassSession(type, coach, room, start, 60, capacity));
    }

    /** Books like the service does: takes a spot, uses a credit, saves a BOOKED booking. */
    private Booking book(Member member, ClassSession session) {
        session.reserveSpot();
        member.getMembership().consumeCredit();
        return bookings.save(Booking.confirmed(member, session, session.getStart().minusDays(2)));
    }

    private void createPerformanceRecords(LocalDate today, Coach ana, Coach marco, Member laura, Member diego) {
        // Run splits ~4:30-5:30 per km; stations: SkiErg, Sled Push, Sled Pull, Burpee Broad Jumps,
        // Rowing, Farmers Carry, Sandbag Lunges, Wall Balls.
        records.save(new HyroxRecord(laura, ana, today.minusDays(1),
                List.of(285L, 300L, 305L, 310L, 312L, 318L, 320L, 330L),
                List.of(260L, 185L, 240L, 300L, 270L, 120L, 280L, 365L)));
        records.save(new StrengthRecord(diego, marco, today.minusDays(2), "Back Squat", new BigDecimal("100"), 5));
        records.save(new StrengthRecord(laura, marco, today.minusDays(2), "Deadlift", new BigDecimal("120"), 3));
    }

    private void createBudget(LocalDate today) {
        int quarter = (today.getMonthValue() - 1) / 3;
        LocalDate quarterStart = LocalDate.of(today.getYear(), quarter * 3 + 1, 1);
        budgets.save(new Budget("Coach pay Q" + (quarter + 1) + " " + today.getYear(), new BigDecimal("3000.00"),
                quarterStart, quarterStart.plusMonths(3).minusDays(1)));
    }
}
