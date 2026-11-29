package com.boxmanager.service;

import com.boxmanager.exception.MemberNotFoundException;
import com.boxmanager.model.Member;
import com.boxmanager.model.Role;
import com.boxmanager.repository.MemberRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class MemberService {

    private final MemberRepository members;
    private final AccessControl access;

    public MemberService(MemberRepository members, AccessControl access) {
        this.members = members;
        this.access = access;
    }

    /** Registers a member and gives them the next code: MEM-0001, MEM-0002, … */
    public Member register(Long actorId, String firstName, String lastName, String email, String phone) {
        access.require(actorId, Role.RECEPTIONIST);
        Member member = new Member(firstName, lastName, email, phone);
        member.assignMemberCode(members.count() + 1);
        return members.save(member);
    }

    @Transactional(readOnly = true)
    public List<Member> search(Long actorId, String query) {
        access.requireActor(actorId);
        if (query == null || query.isBlank()) {
            return members.findAll(Sort.by("lastName", "firstName"));
        }
        String q = query.trim();
        return members.findByFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCaseOrMemberCodeContainingIgnoreCase(q, q, q);
    }

    @Transactional(readOnly = true)
    public Member get(Long actorId, Long memberId) {
        access.requireActor(actorId);
        return findMember(memberId);
    }

    Member findMember(Long memberId) {
        return members.findById(memberId)
                .orElseThrow(() -> new MemberNotFoundException("Member not found: " + memberId));
    }
}
