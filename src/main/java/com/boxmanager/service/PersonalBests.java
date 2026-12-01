package com.boxmanager.service;

import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.StrengthRecord;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A client's personal bests, worked out from their records: the fastest HYROX race, the heaviest estimated
 * one-rep max of each lift, and which records were a new best at the moment they were set (shown as "PR").
 * It only reads the records it is given, so it is easy to test.
 *
 * @param bestHyrox          the record with the shortest total time, or null
 * @param bestLifts          for each lift (as first written), the record with the highest estimated 1RM
 * @param personalBestIds    ids of the records that beat everything the client had done before
 */
public record PersonalBests(HyroxRecord bestHyrox, Map<String, StrengthRecord> bestLifts, Set<Long> personalBestIds) {

    public static PersonalBests of(List<PerformanceRecord> records) {
        List<PerformanceRecord> inOrder = records.stream()
                .sorted(Comparator.comparing(PerformanceRecord::getRecordDate)
                        .thenComparing(PerformanceRecord::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
        HyroxRecord bestHyrox = null;
        Map<String, StrengthRecord> bestByLift = new HashMap<>();      // key: the lift in lower case
        Map<String, String> displayName = new LinkedHashMap<>();       // key -> the lift as first written
        Set<Long> personalBestIds = new HashSet<>();

        for (PerformanceRecord record : inOrder) {
            if (record instanceof HyroxRecord hyrox) {
                if (bestHyrox == null || hyrox.totalTime().compareTo(bestHyrox.totalTime()) < 0) {
                    bestHyrox = hyrox;
                    personalBestIds.add(hyrox.getId());
                }
            } else if (record instanceof StrengthRecord strength) {
                String key = strength.getLift().strip().toLowerCase();
                StrengthRecord best = bestByLift.get(key);
                if (best == null || strength.estimateOneRepMax().compareTo(best.estimateOneRepMax()) > 0) {
                    bestByLift.put(key, strength);
                    displayName.putIfAbsent(key, strength.getLift().strip());
                    personalBestIds.add(strength.getId());
                }
            }
        }
        Map<String, StrengthRecord> bestLifts = new LinkedHashMap<>();
        displayName.forEach((key, name) -> bestLifts.put(name, bestByLift.get(key)));
        return new PersonalBests(bestHyrox, bestLifts, personalBestIds);
    }
}
