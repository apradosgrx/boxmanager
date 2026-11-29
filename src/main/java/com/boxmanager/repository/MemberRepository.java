package com.boxmanager.repository;

import com.boxmanager.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByMemberCode(String memberCode);

    /** Case-insensitive search across name and member code. */
    List<Member> findByFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCaseOrMemberCodeContainingIgnoreCase(
            String firstName, String lastName, String memberCode);
}
