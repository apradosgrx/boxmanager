package com.boxmanager.model;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Base class for a member's performance results. Each subclass has its own table
 * (JOINED inheritance), joined to this table by id.
 */
@Entity
@Table(name = "performance_records")
@Inheritance(strategy = InheritanceType.JOINED)
public abstract class PerformanceRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private Member member;

    @ManyToOne(optional = false)
    private Coach coach;

    private LocalDate recordDate;

    protected PerformanceRecord() {
        // required by JPA
    }

    protected PerformanceRecord(Member member, Coach coach, LocalDate recordDate) {
        this.member = Objects.requireNonNull(member, "member is required");
        this.coach = Objects.requireNonNull(coach, "coach is required");
        this.recordDate = Objects.requireNonNull(recordDate, "recordDate is required");
    }

    public abstract Specialty getSpecialty();

    public abstract String summary();

    public Long getId() {
        return id;
    }

    public Member getMember() {
        return member;
    }

    public Coach getCoach() {
        return coach;
    }

    public LocalDate getRecordDate() {
        return recordDate;
    }

    /** e.g. "2026-11-28 MEM-0001: HYROX total 1:15:00". summary() is abstract, so the subclass decides the text. */
    @Override
    public String toString() {
        return recordDate + " " + member.getMemberCode() + ": " + summary();
    }
}
