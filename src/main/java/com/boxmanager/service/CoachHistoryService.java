package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UserNotFoundException;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import com.boxmanager.repository.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/** The administrator's view of how each coach is doing (see {@link CoachHistory}). */
@Service
@Transactional(readOnly = true)
public class CoachHistoryService {

    private final PersonRepository people;
    private final ClassSessionRepository sessions;
    private final PerformanceRecordRepository records;
    private final AccessControl access;
    private final Clock clock;

    public CoachHistoryService(PersonRepository people, ClassSessionRepository sessions,
                               PerformanceRecordRepository records, AccessControl access, Clock clock) {
        this.people = people;
        this.sessions = sessions;
        this.records = records;
        this.access = access;
        this.clock = clock;
    }

    /** The history of one coach. Administrators only. */
    public CoachHistory historyOf(Long actorId, Long coachId) {
        access.require(actorId, Role.SYS_ADMIN);
        Person person = people.findById(coachId)
                .orElseThrow(() -> new UserNotFoundException("User not found: " + coachId));
        if (!(person instanceof Coach coach)) {
            throw new InvalidRequestException(person.getFullName() + " is not a coach");
        }
        return CoachHistory.of(coach, sessions.findByCoachOrderByStartAsc(coach), records.countByCoach(coach),
                LocalDateTime.now(clock));
    }
}
