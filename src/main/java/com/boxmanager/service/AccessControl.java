package com.boxmanager.service;

import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.AppUserRepository;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Optional;

/** Resolves the acting user and checks their role. Every service calls this before doing work. */
@Component
public class AccessControl {

    private final AppUserRepository users;

    public AccessControl(AppUserRepository users) {
        this.users = users;
    }

    public AppUser requireActor(Long actorId) {
        if (actorId == null) {
            throw new UnauthorizedActionException("No acting user was given");
        }
        return users.findById(actorId)
                .orElseThrow(() -> new UnauthorizedActionException("Unknown user id " + actorId));
    }

    public AppUser require(Long actorId, Role... allowed) {
        AppUser actor = requireActor(actorId);
        boolean permitted = Arrays.asList(allowed).contains(actor.getRole());
        if (!permitted) {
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
