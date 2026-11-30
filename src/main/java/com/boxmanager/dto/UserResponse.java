package com.boxmanager.dto;

import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;

/** A person (client or staff) without the password hash. {@code memberCode} is only set for clients. */
public record UserResponse(Long id, String username, String displayName, Role role, String firstName,
                           String lastName, String email, String phone, String memberCode) {

    public static UserResponse from(Person person) {
        String memberCode = person instanceof Member ? ((Member) person).getMemberCode() : null;
        return new UserResponse(person.getId(), person.getUsername(), person.getFullName(), person.getRole(),
                person.getFirstName(), person.getLastName(), person.getEmail(), person.getPhone(), memberCode);
    }
}
