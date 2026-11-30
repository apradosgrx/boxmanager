package com.boxmanager;

import com.boxmanager.model.Admin;
import com.boxmanager.model.Coach;
import com.boxmanager.model.FinanceOfficer;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Receptionist;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;

/**
 * Builds a person of the class that matches a role (the role now comes from the class, not from a field),
 * already holding a login. Used by the tests that need "a user with role X".
 */
public final class TestPeople {

    private static final String UNUSED_HASH = "unused-hash";

    private TestPeople() {
    }

    /** A new, unsaved person of the right class for {@code role}, with the given username as login. */
    public static Person of(Role role, String username) {
        String first = role.getLabel();
        String email = username + "@boxmanager.test";
        Person person = switch (role) {
            case CLIENT -> new Member(first, "Test", email, null);
            case RECEPTIONIST -> new Receptionist(first, "Test", email, null);
            case HYROX_COACH -> new Coach(first, "Test", email, null, Specialty.HYROX);
            case STRENGTH_COACH -> new Coach(first, "Test", email, null, Specialty.STRENGTH);
            case FINANCE -> new FinanceOfficer(first, "Test", email, null);
            case SYS_ADMIN -> new Admin(first, "Test", email, null);
        };
        person.assignLogin(username, UNUSED_HASH);
        return person;
    }
}
