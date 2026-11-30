package com.boxmanager.service;

import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.PersonRepository;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Optional;

/**
 * Resolves the acting person and checks their role. Every service calls this before doing work.
 * Checks that depend on the target (e.g. "may this person book for that member?") use the
 * {@code can...} methods of {@link Person}, which each subclass overrides.
 */
@Component
public class AccessControl {

    private final PersonRepository users;

    public AccessControl(PersonRepository users) {
        this.users = users;
    }

    public Person requireActor(Long actorId) {
        if (actorId == null) {
            throw new UnauthorizedActionException("No acting user was given");
        }
        return users.findById(actorId)
                .orElseThrow(() -> new UnauthorizedActionException("Unknown user id " + actorId));
    }

    public Person require(Long actorId, Role... allowed) {
        Person actor = requireActor(actorId);
        boolean permitted = Arrays.asList(allowed).contains(actor.getRole());
        if (!permitted) {
            throw new UnauthorizedActionException(
                    "Role " + actor.getRole() + " is not allowed to perform this action");
        }
        return actor;
    }

    /** Lists and searches over all clients: everybody except a client (see {@link Person#canSeeAllClients()}). */
    public Person requireStaff(Long actorId) {
        Person actor = requireActor(actorId);
        if (!actor.canSeeAllClients()) {
            throw new UnauthorizedActionException("Clients cannot see other clients' data");
        }
        return actor;
    }

    /** One client's personal data: staff, or that client themself (see {@link Person#canViewMember}). */
    public Person requireCanView(Long actorId, Member member) {
        return requireCanView(requireActor(actorId), member);
    }

    /** Same check when the acting person is already loaded (so the unknown-user error comes first). */
    public Person requireCanView(Person actor, Member member) {
        if (!actor.canViewMember(member)) {
            throw new UnauthorizedActionException("You can only see your own data");
        }
        return actor;
    }

    /** Invoices, payments and coach pay: only people whose class answers yes to {@link Person#canManageBilling()}. */
    public Person requireBilling(Long actorId) {
        Person actor = requireActor(actorId);
        if (!actor.canManageBilling()) {
            throw new UnauthorizedActionException(
                    "Role " + actor.getRole() + " is not allowed to perform this action");
        }
        return actor;
    }

    /** The class type a coach role may manage: HYROX_COACH → HYROX, STRENGTH_COACH → STRENGTH. */
    public static Optional<Specialty> coachSpecialty(Role role) {
        return switch (role) {
            case HYROX_COACH -> Optional.of(Specialty.HYROX);
            case STRENGTH_COACH -> Optional.of(Specialty.STRENGTH);
            default -> Optional.empty();
        };
    }
}
