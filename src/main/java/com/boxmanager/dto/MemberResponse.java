package com.boxmanager.dto;

import com.boxmanager.model.Member;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/** {@code membership} is left out of the JSON when the member has none. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MemberResponse(Long id, String memberCode, String fullName, String firstName, String lastName,
                             String email, String phone, BigDecimal balance, MembershipResponse membership) {

    public static MemberResponse from(Member member) {
        MembershipResponse membership = member.getMembership() == null
                ? null : MembershipResponse.from(member.getMembership());
        return new MemberResponse(member.getId(), member.getMemberCode(), member.getFullName(),
                member.getFirstName(), member.getLastName(), member.getEmail(), member.getPhone(),
                member.getBalance(), membership);
    }
}
