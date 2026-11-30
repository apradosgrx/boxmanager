package com.boxmanager.service;

import com.boxmanager.model.AuditEntry;
import com.boxmanager.model.Booking;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.model.Payment;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.repository.AuditEntryRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import com.boxmanager.repository.NotificationLogRepository;
import com.boxmanager.repository.PersonRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes a readable copy of all the data to a JSON file, so anyone can open it and see what is stored
 * (people, plans, classes, bookings, invoices, notifications, audit log).
 *
 * <p>The real storage is the H2 database file. This JSON is only a copy: it is written at startup, at
 * shutdown and when the administrator asks for it, and it is never read back. Passwords (hashes) are never
 * written. A failed export is logged but never stops the application.
 */
@Service
public class DataExportService {

    private static final Logger log = LoggerFactory.getLogger(DataExportService.class);

    private final PersonRepository people;
    private final MembershipPlanRepository plans;
    private final ClassSessionRepository sessions;
    private final BookingRepository bookings;
    private final InvoiceRepository invoices;
    private final NotificationLogRepository notifications;
    private final AuditEntryRepository audit;
    private final AccessControl access;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Clock clock;
    private final boolean enabled;
    private final Path file;

    public DataExportService(PersonRepository people, MembershipPlanRepository plans, ClassSessionRepository sessions,
                             BookingRepository bookings, InvoiceRepository invoices,
                             NotificationLogRepository notifications, AuditEntryRepository audit,
                             AccessControl access, TransactionTemplate tx, ObjectMapper json, Clock clock,
                             @Value("${boxmanager.export.enabled:true}") boolean enabled,
                             @Value("${boxmanager.export.path:data/boxmanager-export.json}") String path) {
        this.people = people;
        this.plans = plans;
        this.sessions = sessions;
        this.bookings = bookings;
        this.invoices = invoices;
        this.notifications = notifications;
        this.audit = audit;
        this.access = access;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
        this.enabled = enabled;
        this.file = Path.of(path);
    }

    /** The administrator asks for a fresh copy. Returns the file that was written. */
    public Path exportNow(Long actorId) {
        access.require(actorId, Role.SYS_ADMIN);
        return write();
    }

    /** Startup and shutdown copy. Does nothing when {@code boxmanager.export.enabled=false}. */
    public void exportIfEnabled() {
        if (enabled) {
            try {
                write();
            } catch (RuntimeException e) {
                log.warn("Could not write the JSON copy of the data: {}", e.getMessage());
            }
        }
    }

    @PreDestroy
    void exportAtShutdown() {
        exportIfEnabled();
    }

    /** Builds the document inside one read transaction (the invoices load their payments lazily) and saves it. */
    private Path write() {
        Map<String, Object> document = tx.execute(status -> buildDocument());
        try {
            Path folder = file.toAbsolutePath().getParent();
            Files.createDirectories(folder);
            // Write to a temporary file first, so a half-written file never replaces a good one.
            Path target = file.toAbsolutePath();
            Path temporary = folder.resolve(target.getFileName() + ".tmp");
            json.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), document);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Could not write " + file + ": " + e.getMessage(), e);
        }
        log.info("JSON copy of the data written to {}", file.toAbsolutePath());
        return file.toAbsolutePath();
    }

    private Map<String, Object> buildDocument() {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("exportedAt", LocalDateTime.now(clock));
        document.put("note", "A read-only copy of the BoxManager data. The real storage is the H2 database in this folder.");
        document.put("people", people.findAll().stream().map(DataExportService::person).toList());
        document.put("plans", plans.findAll().stream().map(DataExportService::plan).toList());
        document.put("sessions", sessions.findAll().stream().map(DataExportService::session).toList());
        document.put("bookings", bookings.findAll().stream().map(DataExportService::booking).toList());
        document.put("invoices", invoices.findAll().stream().map(DataExportService::invoice).toList());
        document.put("notifications", notifications.findAll().stream().map(DataExportService::notification).toList());
        document.put("audit", audit.findAll().stream().map(DataExportService::auditEntry).toList());
        return document;
    }

    private static Map<String, Object> person(Person person) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", person.getId());
        row.put("role", person.getRole());
        row.put("firstName", person.getFirstName());
        row.put("lastName", person.getLastName());
        row.put("email", person.getEmail());
        row.put("phone", person.getPhone());
        row.put("username", person.getUsername());
        if (person instanceof Coach coach) {
            row.put("specialty", coach.getSpecialty());
        }
        if (person instanceof Member member) {
            row.put("memberCode", member.getMemberCode());
            row.put("balance", member.getBalance());
            Membership membership = member.getMembership();
            if (membership != null) {
                Map<String, Object> plan = new LinkedHashMap<>();
                plan.put("plan", membership.getPlan().getName());
                plan.put("startDate", membership.getStartDate());
                plan.put("endDate", membership.getEndDate());
                plan.put("classesUsed", membership.getClassesUsed());
                plan.put("frozen", membership.isFrozen());
                row.put("membership", plan);
            }
        }
        return row;
    }

    private static Map<String, Object> plan(MembershipPlan plan) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", plan.getId());
        row.put("name", plan.getName());
        row.put("monthlyPrice", plan.getMonthlyPrice());
        row.put("description", plan.toString());
        return row;
    }

    private static Map<String, Object> session(ClassSession session) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", session.getId());
        row.put("type", session.getType());
        row.put("coach", session.getCoach().getFullName());
        row.put("room", session.getRoom());
        row.put("start", session.getStart());
        row.put("durationMinutes", session.getDurationMinutes());
        row.put("capacity", session.getCapacity());
        row.put("booked", session.getBookedCount());
        row.put("attended", session.getAttendedCount());
        row.put("status", session.getStatus());
        row.put("attendanceConfirmed", session.isAttendanceConfirmed());
        return row;
    }

    private static Map<String, Object> booking(Booking booking) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", booking.getId());
        row.put("memberCode", booking.getMember().getMemberCode());
        row.put("sessionId", booking.getSession().getId());
        row.put("status", booking.getStatus());
        row.put("bookedAt", booking.getBookedAt());
        row.put("waitlistPosition", booking.getWaitlistPosition());
        return row;
    }

    private static Map<String, Object> invoice(Invoice invoice) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("code", invoice.getCode());
        row.put("memberCode", invoice.getMember().getMemberCode());
        row.put("amount", invoice.getAmount());
        row.put("paid", invoice.getPaidTotal());
        row.put("issueDate", invoice.getIssueDate());
        row.put("dueDate", invoice.getDueDate());
        List<Map<String, Object>> payments = new ArrayList<>();
        for (Payment payment : invoice.getPayments()) {
            Map<String, Object> paid = new LinkedHashMap<>();
            paid.put("amount", payment.getAmount());
            paid.put("date", payment.getPaymentDate());
            payments.add(paid);
        }
        row.put("payments", payments);
        return row;
    }

    private static Map<String, Object> notification(NotificationLog notification) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", notification.getId());
        row.put("to", notification.getRecipient().getEmail());
        row.put("channel", notification.getChannel());
        row.put("message", notification.getMessage());
        row.put("sentAt", notification.getSentAt());
        return row;
    }

    private static Map<String, Object> auditEntry(AuditEntry entry) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("timestamp", entry.getTimestamp());
        row.put("user", entry.getUserName());
        row.put("action", entry.getAction());
        row.put("entity", entry.getEntity());
        row.put("oldValue", entry.getOldValue());
        row.put("newValue", entry.getNewValue());
        return row;
    }
}
