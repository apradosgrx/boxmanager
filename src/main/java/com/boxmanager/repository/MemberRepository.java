package com.boxmanager.repository;

import com.boxmanager.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByMemberCode(String memberCode);

    /** The highest member code in use, e.g. "MEM-0007" (codes are zero-padded, so text order = number order). */
    @Query("select max(m.memberCode) from Member m")
    Optional<String> findHighestMemberCode();

    /** Case-insensitive search across name and member code. */
    List<Member> findByFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCaseOrMemberCodeContainingIgnoreCase(
            String firstName, String lastName, String memberCode);
}
