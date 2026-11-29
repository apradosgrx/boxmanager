package com.boxmanager.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A full HYROX race result: 8 run splits and 8 station times, in seconds.
 * The run/station order matches the race order.
 */
@Entity
@Table(name = "hyrox_records")
public class HyroxRecord extends PerformanceRecord {

    public static final int RUN_COUNT = 8;
    public static final int STATION_COUNT = 8;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "hyrox_run_splits", joinColumns = @JoinColumn(name = "record_id"))
    @OrderColumn(name = "run_index")
    @Column(name = "seconds", nullable = false)
    private List<Long> runSplitSeconds = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "hyrox_station_times", joinColumns = @JoinColumn(name = "record_id"))
    @OrderColumn(name = "station_index")
    @Column(name = "seconds", nullable = false)
    private List<Long> stationSeconds = new ArrayList<>();

    protected HyroxRecord() {
        // required by JPA
    }

    public HyroxRecord(Member member, Coach coach, LocalDate recordDate,
                       List<Long> runSplitSeconds, List<Long> stationSeconds) {
        super(member, coach, recordDate);
        if (runSplitSeconds == null || runSplitSeconds.size() != RUN_COUNT) {
            throw new IllegalArgumentException("a HYROX record needs exactly " + RUN_COUNT + " run splits");
        }
        if (stationSeconds == null || stationSeconds.size() != STATION_COUNT) {
            throw new IllegalArgumentException("a HYROX record needs exactly " + STATION_COUNT + " station times");
        }
        requireNonNegative(runSplitSeconds, "run split");
        requireNonNegative(stationSeconds, "station time");
        this.runSplitSeconds = new ArrayList<>(runSplitSeconds);
        this.stationSeconds = new ArrayList<>(stationSeconds);
    }

    private static void requireNonNegative(List<Long> values, String label) {
        for (Long value : values) {
            if (value == null || value < 0) {
                throw new IllegalArgumentException(label + " must be zero or more seconds");
            }
        }
    }

    /** Sum of all run splits and station times. */
    public Duration totalTime() {
        long total = 0;
        for (long seconds : runSplitSeconds) {
            total += seconds;
        }
        for (long seconds : stationSeconds) {
            total += seconds;
        }
        return Duration.ofSeconds(total);
    }

    @Override
    public Specialty getSpecialty() {
        return Specialty.HYROX;
    }

    @Override
    public String summary() {
        Duration total = totalTime();
        return String.format("HYROX total %d:%02d:%02d",
                total.toHours(), total.toMinutesPart(), total.toSecondsPart());
    }

    public List<Long> getRunSplitSeconds() {
        return List.copyOf(runSplitSeconds);
    }

    public List<Long> getStationSeconds() {
        return List.copyOf(stationSeconds);
    }
}
