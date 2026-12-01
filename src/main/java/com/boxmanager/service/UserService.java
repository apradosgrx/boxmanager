package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.exception.UserNotFoundException;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.NotificationLogRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import com.boxmanager.repository.PersonRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The admin's user management: list everybody, edit a person's name and contact details, give a staff member another
 * role, delete a client or a staff member (never an administrator).
 * What the admin may do is asked to the acting person's own class ({@link Person#canEditUsers()},
 * {@link Person#canDelete(Person)}), so only an {@link com.boxmanager.model.Admin} gets through.
 * Every change is written to the audit log.
 */
@Service
@Transactional
public class UserService {

    private final PersonRepository people;
    private final BookingRepository bookings;
    private final ClassSessionRepository sessions;
    private final InvoiceRepository invoices;
    private final PerformanceRecordRepository records;
    private final NotificationLogRepository notifications;
    private final BookingService bookingService;
    private final AuditService audit;
    private final AccessControl access;

    public UserService(PersonRepository people, BookingRepository bookings, ClassSessionRepository sessions,
                       InvoiceRepository invoices,
                       PerformanceRecordRepository records, NotificationLogRepository notifications,
                       BookingService bookingService, AuditService audit, AccessControl access) {
        this.people = people;
        this.bookings = bookings;
        this.sessions = sessions;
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
     * Deletes a person (admin only). Administrator accounts can never be deleted, the admin's own included.
     * A client who still owes money cannot be deleted; their booked spots are freed and offered to the waitlist,
     * and their bookings, results, notifications and (fully paid) invoices go with them. A coach who has taught
     * classes or recorded results cannot be deleted either: that history belongs to the gym.
     */
    public void deleteUser(Long actorId, Long personId) {
        Person actor = requireUserAdmin(actorId);
        Person target = findPerson(personId);
        if (!actor.canDelete(target)) {
            throw new UnauthorizedActionException("Administrator accounts cannot be deleted, so nobody can lock the "
                    + "gym out: " + target.getFullName() + " is an administrator");
        }
        if (target instanceof Member member) {
            deleteClient(actor, member);
        } else {
            deleteStaff(actor, target);
        }
    }

    private void deleteClient(Person actor, Member member) {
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

    private void deleteStaff(Person actor, Person staff) {
        if (hasCoachingHistory(staff)) {
            throw new InvalidRequestException(staff.getFullName() + " has classes in the schedule or recorded results, so the "
                    + "account cannot be deleted: classes and results point to the coach and that history belongs to the gym. "
                    + "The coach's history stays available on the People page");
        }
        people.delete(staff);
        audit.record(actor.getAuditName(), "STAFF_DELETED", "User " + label(staff), details(staff) + ", "
                + staff.getRole().getLabel(), null);
    }

    /**
     * Gives a staff member another role (admin only). Not your own role, not a client's. A coach with classes
     * or recorded results keeps being a coach, so the history stays attached to a coach.
     */
    public Person changeStaffRole(Long actorId, Long personId, Role newRole) {
        Person actor = requireUserAdmin(actorId);
        Person target = findPerson(personId);
        if (java.util.Objects.equals(target.getId(), actor.getId())) {
            throw new InvalidRequestException("You cannot change your own role");
        }
        if (target instanceof Member) {
            throw new InvalidRequestException(target.getFullName() + " is a client: clients have no staff role");
        }
        if (newRole == null || newRole == Role.CLIENT) {
            throw new InvalidRequestException("Choose a staff role");
        }
        if (newRole == target.getRole()) {
            throw new InvalidRequestException(target.getFullName() + " is already " + newRole.getLabel());
        }
        if (hasCoachingHistory(target)) {
            throw new InvalidRequestException(target.getFullName() + " has classes in the schedule or recorded results, so they "
                    + "stay a coach: their history must stay with a coach");
        }
        Role before = target.getRole();
        switch (newRole) {
            case SYS_ADMIN -> people.changeType(personId, "ADMIN", null);
            case RECEPTIONIST -> people.changeType(personId, "RECEPTIONIST", null);
            case FINANCE -> people.changeType(personId, "FINANCE", null);
            case HYROX_COACH -> people.changeType(personId, "COACH", Specialty.HYROX.name());
            case STRENGTH_COACH -> people.changeType(personId, "COACH", Specialty.STRENGTH.name());
            default -> throw new InvalidRequestException("Choose a staff role");
        }
        Person changed = findPerson(personId);
        audit.record(actor.getAuditName(), "USER_ROLE_CHANGED", "User " + label(changed), before.name(), newRole.name());
        return changed;
    }

    /** Ids of the coaches who have classes in the schedule or recorded results: their account and role cannot be removed. */
    @Transactional(readOnly = true)
    public Set<Long> coachesWithHistory(Long actorId) {
        requireUserAdmin(actorId);
        Set<Long> ids = new HashSet<>();
        for (Person person : people.findAll()) {
            if (hasCoachingHistory(person)) {
                ids.add(person.getId());
            }
        }
        return ids;
    }

    private boolean hasCoachingHistory(Person person) {
        return person instanceof Coach coach && (sessions.existsByCoach(coach) || records.existsByCoach(coach));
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
