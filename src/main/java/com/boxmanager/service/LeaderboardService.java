package com.boxmanager.service;

import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Role;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.repository.PerformanceRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The gym leaderboard: the best HYROX times and the heaviest lifts. Privacy first: only clients who switched
 * "Show my best results on the leaderboard" on in their profile appear, each with their best result only, and
 * only as first name and the initial of the last name. Clients, reception, coaches and the administrator can read
 * it; finance cannot (it has nothing to do with money).
 */
@Service
@Transactional(readOnly = true)
public class LeaderboardService {

    /** One line of the HYROX board: the client's fastest race. */
    public record HyroxEntry(int rank, String name, long totalSeconds, LocalDate date, boolean mine) {
    }

    /** One line of a lift board: the client's best estimated one-rep max of that lift. */
    public record StrengthEntry(int rank, String name, BigDecimal oneRepMax, BigDecimal weightKg, int reps,
                                LocalDate date, boolean mine) {
    }

    private static final Role[] READERS = {Role.CLIENT, Role.RECEPTIONIST, Role.HYROX_COACH, Role.STRENGTH_COACH,
            Role.SYS_ADMIN};

    private final PerformanceRecordRepository records;
    private final AccessControl access;

    public LeaderboardService(PerformanceRecordRepository records, AccessControl access) {
        this.records = records;
        this.access = access;
    }

    /** The fastest HYROX races, one per client, fastest first. */
    public List<HyroxEntry> hyrox(Long actorId, int limit) {
        access.require(actorId, READERS);
        Map<Long, HyroxRecord> bestPerMember = new HashMap<>();
        for (PerformanceRecord record : records.findAll()) {
            if (record instanceof HyroxRecord hyrox && hyrox.getMember().isShownOnLeaderboard()) {
                bestPerMember.merge(hyrox.getMember().getId(), hyrox, (a, b) -> faster(a, b));
            }
        }
        List<HyroxRecord> sorted = bestPerMember.values().stream()
                .sorted(Comparator.comparing((HyroxRecord r) -> r.totalTime()).thenComparing(PerformanceRecord::getRecordDate))
                .limit(limit).toList();
        List<HyroxEntry> board = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            HyroxRecord record = sorted.get(i);
            board.add(new HyroxEntry(i + 1, publicName(record.getMember()), record.totalTime().getSeconds(),
                    record.getRecordDate(), record.getMember().getId().equals(actorId)));
        }
        return board;
    }

    /** The heaviest estimated one-rep maxes of one lift, one per client, heaviest first. */
    public List<StrengthEntry> strength(Long actorId, String lift, int limit) {
        access.require(actorId, READERS);
        String wanted = lift == null ? "" : lift.strip();
        Map<Long, StrengthRecord> bestPerMember = new HashMap<>();
        for (PerformanceRecord record : records.findAll()) {
            if (record instanceof StrengthRecord strength && strength.getLift().strip().equalsIgnoreCase(wanted)
                    && strength.getMember().isShownOnLeaderboard()) {
                bestPerMember.merge(strength.getMember().getId(), strength, (a, b) -> stronger(a, b));
            }
        }
        List<StrengthRecord> sorted = bestPerMember.values().stream()
                .sorted(Comparator.comparing((StrengthRecord r) -> r.estimateOneRepMax()).reversed()
                        .thenComparing(PerformanceRecord::getRecordDate))
                .limit(limit).toList();
        List<StrengthEntry> board = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            StrengthRecord record = sorted.get(i);
            board.add(new StrengthEntry(i + 1, publicName(record.getMember()), record.estimateOneRepMax(),
                    record.getWeightKg(), record.getReps(), record.getRecordDate(), record.getMember().getId().equals(actorId)));
        }
        return board;
    }

    /** The lifts that have at least one result on the leaderboard, in alphabetical order. */
    public List<String> lifts(Long actorId) {
        access.require(actorId, READERS);
        Map<String, String> lifts = new TreeMap<>();
        for (PerformanceRecord record : records.findAll()) {
            if (record instanceof StrengthRecord strength && strength.getMember().isShownOnLeaderboard()) {
                lifts.putIfAbsent(strength.getLift().strip().toLowerCase(), strength.getLift().strip());
            }
        }
        return new ArrayList<>(lifts.values());
    }

    private static HyroxRecord faster(HyroxRecord a, HyroxRecord b) {
        int byTime = a.totalTime().compareTo(b.totalTime());
        if (byTime != 0) {
            return byTime < 0 ? a : b;
        }
        return a.getRecordDate().isBefore(b.getRecordDate()) ? a : b;
    }

    private static StrengthRecord stronger(StrengthRecord a, StrengthRecord b) {
        int byWeight = a.estimateOneRepMax().compareTo(b.estimateOneRepMax());
        if (byWeight != 0) {
            return byWeight > 0 ? a : b;
        }
        return a.getRecordDate().isBefore(b.getRecordDate()) ? a : b;
    }

    /** "Laura G.": the first name and the initial of the last name, never more. */
    static String publicName(Member member) {
        String last = member.getLastName().strip();
        return member.getFirstName().strip() + (last.isEmpty() ? "" : " " + last.substring(0, 1).toUpperCase() + ".");
    }
}
