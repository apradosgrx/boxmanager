package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Fills the schedule from a weekly template, like a real gym's timetable: several HYROX and several strength
 * classes every day (fewer at the weekend). Coaches of the right specialty take the slots in turn.
 *
 * <p>It only adds what is missing: a slot is skipped when a class of that type already starts at that time, when
 * the time is in the past, or when the coach or room is busy (the same rules as {@link ScheduleService}). So it
 * is safe to run again and again: at startup, every few hours, and from the receptionist's button.
 */
@Service
public class ScheduleGeneratorService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleGeneratorService.class);

    static final int DEFAULT_WEEKS = 4;
    static final int MAX_WEEKS = 12;
    private static final int DURATION_MINUTES = 60;
    private static final Set<DayOfWeek> WEEKDAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);

    /** One recurring class: on these days, at this time. */
    private record Slot(Specialty type, Set<DayOfWeek> days, LocalTime time) {
    }

    private static final List<Slot> TEMPLATE = List.of(
            new Slot(Specialty.HYROX, WEEKDAYS, LocalTime.of(7, 0)),
            new Slot(Specialty.HYROX, WEEKDAYS, LocalTime.of(9, 30)),
            new Slot(Specialty.HYROX, WEEKDAYS, LocalTime.of(12, 15)),
            new Slot(Specialty.HYROX, WEEKDAYS, LocalTime.of(18, 0)),
            new Slot(Specialty.HYROX, WEEKDAYS, LocalTime.of(19, 30)),
            new Slot(Specialty.HYROX, EnumSet.of(DayOfWeek.SATURDAY), LocalTime.of(9, 0)),
            new Slot(Specialty.HYROX, EnumSet.of(DayOfWeek.SATURDAY), LocalTime.of(10, 30)),
            new Slot(Specialty.HYROX, EnumSet.of(DayOfWeek.SUNDAY), LocalTime.of(10, 0)),
            new Slot(Specialty.STRENGTH, WEEKDAYS, LocalTime.of(8, 0)),
            new Slot(Specialty.STRENGTH, WEEKDAYS, LocalTime.of(10, 30)),
            new Slot(Specialty.STRENGTH, WEEKDAYS, LocalTime.of(17, 0)),
            new Slot(Specialty.STRENGTH, WEEKDAYS, LocalTime.of(18, 30)),
            new Slot(Specialty.STRENGTH, WEEKDAYS, LocalTime.of(20, 0)),
            new Slot(Specialty.STRENGTH, EnumSet.of(DayOfWeek.SATURDAY), LocalTime.of(10, 0)),
            new Slot(Specialty.STRENGTH, EnumSet.of(DayOfWeek.SATURDAY), LocalTime.of(11, 30)),
            new Slot(Specialty.STRENGTH, EnumSet.of(DayOfWeek.SUNDAY), LocalTime.of(11, 30)));

    private final ScheduleService scheduleService;
    private final ClassSessionRepository sessions;
    private final CoachRepository coaches;
    private final AccessControl access;
    private final Clock clock;
    private final boolean autoGenerate;

    public ScheduleGeneratorService(ScheduleService scheduleService, ClassSessionRepository sessions,
                                    CoachRepository coaches, AccessControl access, Clock clock,
                                    @Value("${boxmanager.schedule.auto-generate:true}") boolean autoGenerate) {
        this.scheduleService = scheduleService;
        this.sessions = sessions;
        this.coaches = coaches;
        this.access = access;
        this.clock = clock;
        this.autoGenerate = autoGenerate;
    }

    /** The receptionist asks for the next {@code weeks} weeks to be filled. Returns how many classes were added. */
    @Transactional
    public int generate(Long actorId, int weeks) {
        access.require(actorId, Role.RECEPTIONIST);
        if (weeks < 1 || weeks > MAX_WEEKS) {
            throw new InvalidRequestException("Choose between 1 and " + MAX_WEEKS + " weeks");
        }
        return generateFrom(LocalDate.now(clock), weeks);
    }

    /** Startup job: keeps the next weeks filled. Does nothing when {@code boxmanager.schedule.auto-generate=false}. */
    @Transactional
    public void topUpIfEnabled() {
        if (autoGenerate) {
            int created = generateFrom(LocalDate.now(clock), DEFAULT_WEEKS);
            if (created > 0) {
                log.info("Schedule: added {} class(es) for the next {} weeks", created, DEFAULT_WEEKS);
            }
        }
    }

    /** Runs again every few hours, so the schedule never runs out while the application stays up. */
    @Scheduled(fixedRateString = "${boxmanager.schedule.top-up-ms:21600000}",
            initialDelayString = "${boxmanager.schedule.top-up-initial-delay-ms:21600000}")
    public void scheduledTopUp() {
        topUpIfEnabled();
    }

    /** Adds the missing classes from {@code from} for {@code weeks} weeks (public so the tests can fix the start date). */
    @Transactional
    public int generateFrom(LocalDate from, int weeks) {
        LocalDateTime now = LocalDateTime.now(clock);
        int created = 0;
        for (int offset = 0; offset < weeks * 7; offset++) {
            LocalDate day = from.plusDays(offset);
            List<ClassSession> existing = sessions.findByStartBetweenOrderByStartAsc(
                    day.atStartOfDay(), day.plusDays(1).atStartOfDay());
            for (Slot slot : TEMPLATE) {
                if (!slot.days().contains(day.getDayOfWeek())) {
                    continue;
                }
                LocalDateTime start = day.atTime(slot.time());
                boolean alreadyThere = existing.stream()
                        .anyMatch(s -> s.getType() == slot.type() && s.getStart().equals(start));
                if (start.isBefore(now) || alreadyThere) {
                    continue;
                }
                if (addClass(slot, start, existing, created)) {
                    created++;
                }
            }
        }
        return created;
    }

    /** Creates one class with the next coach in turn; a busy coach or room just means "try the next coach, else skip the slot". */
    private boolean addClass(Slot slot, LocalDateTime start, List<ClassSession> existing, int counter) {
        List<Coach> specialists = coaches.findAll().stream()
                .filter(c -> c.canTeach(slot.type()))
                .sorted(Comparator.comparing(Coach::getId)).toList();
        if (specialists.isEmpty()) {
            return false;
        }
        for (int attempt = 0; attempt < specialists.size(); attempt++) {
            Coach coach = specialists.get((slotNumber(slot, start) + attempt) % specialists.size());
            Optional<ClassSession> added = scheduleService.createGenerated(slot.type(), coach.getId(),
                    roomFor(slot.type()), start, DURATION_MINUTES, capacityFor(slot.type()));
            if (added.isPresent()) {
                existing.add(added.get());
                return true;
            }
            log.debug("Schedule: {} at {} is busy with {}; trying the next coach", slot.type(), start, coach.getFullName());
        }
        return false;
    }

    /** Which coach goes first: alternates from one slot to the next so the work is shared. */
    private static int slotNumber(Slot slot, LocalDateTime start) {
        return TEMPLATE.indexOf(slot) + start.getDayOfYear();
    }

    private static String roomFor(Specialty type) {
        return type == Specialty.HYROX ? "HYROX Arena" : "Strength Floor";
    }

    private static int capacityFor(Specialty type) {
        return type == Specialty.HYROX ? 14 : 10;
    }
}
