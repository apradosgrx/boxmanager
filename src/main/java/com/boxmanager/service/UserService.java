package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.exception.UserNotFoundException;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.NotificationLogRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import com.boxmanager.repository.PersonRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The admin's user management: list everybody, edit a person's name and contact details, delete a client.
 * What the admin may do is asked to the acting person's own class ({@link Person#canEditUsers()},
 * {@link Person#canDelete(Person)}), so only an {@link com.boxmanager.model.Admin} gets through.
 * Every change is written to the audit log.
 */
@Service
@Transactional
public class UserService {

    private final PersonRepository people;
    private final BookingRepository bookings;
    private final InvoiceRepository invoices;
    private final PerformanceRecordRepository records;
    private final NotificationLogRepository notifications;
    private final BookingService bookingService;
    private final AuditService audit;
    private final AccessControl access;

    public UserService(PersonRepository people, BookingRepository bookings, InvoiceRepository invoices,
                       PerformanceRecordRepository records, NotificationLogRepository notifications,
                       BookingService bookingService, AuditService audit, AccessControl access) {
        this.people = people;
        this.bookings = bookings;
        this.invoices = invoices;
        this.records = records;
        this.notifications = notifications;
        this.bookingService = bookingService;
        this.audit = audit;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<Person> list(Long actorId) {
        requireUserAdmin(actorId);
        return people.findAll(Sort.by("lastName", "firstName"));
    }

    /** What each client still owes (only the ones who owe something), by client id. Admin only. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> outstandingByClient(Long actorId) {
        requireUserAdmin(actorId);
        Map<Long, BigDecimal> owed = new HashMap<>();
        for (Invoice invoice : invoices.findAll()) {
            if (invoice.outstanding().signum() > 0) {
                owed.merge(invoice.getMember().getId(), invoice.outstanding(), BigDecimal::add);
            }
        }
        return owed;
    }

    /** Changes a person's name, email and phone (admin only). */
    public Person updateDetails(Long actorId, Long personId, String firstName, String lastName,
                                String email, String phone) {
        Person actor = requireUserAdmin(actorId);
        Person person = findPerson(personId);
        String before = details(person);
        person.updateDetails(firstName.trim(), lastName.trim(), email.trim(),
                phone == null || phone.isBlank() ? null : phone.trim());
        audit.record(actor.getAuditName(), "USER_UPDATED", "User " + label(person), before, details(person));
        return people.save(person);
    }

    /**
     * Deletes a client (admin only; staff accounts cannot be deleted). A client who still owes money cannot
     * be deleted. Their booked spots are freed and offered to the waitlist, and their bookings, results,
     * notifications and (fully paid) invoices are removed with them.
     */
    public void deleteClient(Long actorId, Long personId) {
        Person actor = requireUserAdmin(actorId);
        Person target = findPerson(personId);
        if (!actor.canDelete(target)) {
            throw new UnauthorizedActionException("Only clients can be deleted; " + target.getFullName()
                    + " is " + target.getRole().getLabel());
        }
        Member member = (Member) target;
        List<Invoice> memberInvoices = invoices.findByMemberOrderByIssueDateDesc(member);
        BigDecimal owed = memberInvoices.stream().map(Invoice::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (owed.signum() > 0) {
            throw new InvalidRequestException(member.getFullName() + " still owes " + owed
                    + " EUR; record the payment before deleting the client");
        }
        bookingService.releaseAllFor(member);
        bookings.deleteAll(bookings.findByMemberOrderByBookedAtDesc(member));
        records.deleteAll(records.findByMemberOrderByRecordDateDesc(member));
        notifications.deleteAll(notifications.findByRecipient(member));
        invoices.deleteAll(memberInvoices);
        people.delete(member);
        audit.record(actor.getAuditName(), "CLIENT_DELETED", "User " + label(member), details(member), null);
    }

    private Person requireUserAdmin(Long actorId) {
        Person actor = access.requireActor(actorId);
        if (!actor.canEditUsers()) {
            throw new UnauthorizedActionException("Role " + actor.getRole() + " is not allowed to perform this action");
        }
        return actor;
    }

    private Person findPerson(Long personId) {
        return people.findById(personId)
                .orElseThrow(() -> new UserNotFoundException("User not found: " + personId));
    }

    private static String label(Person person) {
        return person.getUsername() != null ? person.getUsername() : person.getFullName();
    }

    private static String details(Person person) {
        return person.getFullName() + ", " + person.getEmail() + (person.getPhone() == null ? "" : ", " + person.getPhone());
    }
}
