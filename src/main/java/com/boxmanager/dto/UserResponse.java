package com.boxmanager.dto;

import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;

/**
 * A person (client or staff) without the password hash. {@code memberCode} and {@code planName} are only set for
 * clients (and {@code planName} only when they have a plan).
 */
public record UserResponse(Long id, String username, String displayName, Role role, String firstName,
                           String lastName, String email, String phone, String memberCode, String planName) {

    public static UserResponse from(Person person) {
        String memberCode = null;
        String planName = null;
        if (person instanceof Member member) {
            memberCode = member.getMemberCode();
            planName = member.getMembership() == null ? null : member.getMembership().getPlan().getName();
        }
        return new UserResponse(person.getId(), person.getUsername(), person.getFullName(), person.getRole(),
                person.getFirstName(), person.getLastName(), person.getEmail(), person.getPhone(), memberCode, planName);
    }
}
