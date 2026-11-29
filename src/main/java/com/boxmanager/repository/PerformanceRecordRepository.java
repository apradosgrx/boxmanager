package com.boxmanager.repository;

import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PerformanceRecordRepository extends JpaRepository<PerformanceRecord, Long> {

    List<PerformanceRecord> findByMemberOrderByRecordDateDesc(Member member);
}
