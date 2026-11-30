package com.boxmanager.service;

import com.boxmanager.exception.CoachNotFoundException;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Coach;
import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

/**
 * Business rule 7 for performance data: only a HYROX_COACH writes HYROX records, only a
 * STRENGTH_COACH writes strength records, and a RECEPTIONIST cannot read records at all.
 */
@Service
@Transactional
public class PerformanceService {

    private final PerformanceRecordRepository records;
    private final CoachRepository coaches;
    private final MemberService memberService;
    private final AccessControl access;

    public PerformanceService(PerformanceRecordRepository records, CoachRepository coaches,
                              MemberService memberService, AccessControl access) {
        this.records = records;
        this.coaches = coaches;
        this.memberService = memberService;
        this.access = access;
    }

    public HyroxRecord addHyroxRecord(Long actorId, Long memberId, Long coachId, LocalDate date,
                                      List<Long> runSplitSeconds, List<Long> stationSeconds) {
        access.require(actorId, Role.HYROX_COACH);
        Member member = memberService.findMember(memberId);
        Coach coach = requireCoach(coachId, Specialty.HYROX);
        return records.save(build(() -> new HyroxRecord(member, coach, date, runSplitSeconds, stationSeconds)));
    }

    public StrengthRecord addStrengthRecord(Long actorId, Long memberId, Long coachId, LocalDate date,
                                            String lift, BigDecimal weightKg, int reps) {
        access.require(actorId, Role.STRENGTH_COACH);
        Member member = memberService.findMember(memberId);
        Coach coach = requireCoach(coachId, Specialty.STRENGTH);
        return records.save(build(() -> new StrengthRecord(member, coach, date, lift, weightKg, reps)));
    }

    @Transactional(readOnly = true)
    public List<PerformanceRecord> listForMember(Long actorId, Long memberId) {
        Person actor = access.requireActor(actorId);
        boolean performanceStaff = actor.getRole() == Role.HYROX_COACH || actor.getRole() == Role.STRENGTH_COACH
                || actor.getRole() == Role.SYS_ADMIN;
        if (!performanceStaff && actor.getRole() != Role.CLIENT) {
            throw new UnauthorizedActionException("Role " + actor.getRole() + " is not allowed to see these results");
        }
        Member member = memberService.findMember(memberId);
        if (!performanceStaff) {
            access.requireCanView(actor, member); // a client sees only their own results
        }
        return records.findByMemberOrderByRecordDateDesc(member);
    }

    private Coach requireCoach(Long coachId, Specialty specialty) {
        Coach coach = coaches.findById(coachId)
                .orElseThrow(() -> new CoachNotFoundException("Coach not found: " + coachId));
        if (!coach.canTeach(specialty)) {
            throw new InvalidRequestException(coach.getFullName() + " is not a " + specialty + " coach");
        }
        return coach;
    }

    private static <T> T build(Supplier<T> constructor) {
        try {
            return constructor.get();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }
}
