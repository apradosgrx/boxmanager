package com.boxmanager.repository;

import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.SessionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ClassSessionRepository extends JpaRepository<ClassSession, Long> {

    /**
     * Scheduled sessions that use the same coach or the same room and start in the window.
     * The service applies the exact time-overlap check with {@link ClassSession#overlapsWith}.
     */
    @Query("select s from ClassSession s "
            + "where (s.coach = :coach or s.room = :room) "
            + "and s.status = :status "
            + "and s.start between :from and :to")
    List<ClassSession> findConflictCandidates(@Param("coach") Coach coach,
                                              @Param("room") String room,
                                              @Param("status") SessionStatus status,
                                              @Param("from") LocalDateTime from,
                                              @Param("to") LocalDateTime to);

    List<ClassSession> findByStartBetweenOrderByStartAsc(LocalDateTime from, LocalDateTime to);

    List<ClassSession> findByCoachOrderByStartAsc(Coach coach);

    boolean existsByCoach(Coach coach);

    List<ClassSession> findByCoachAndStartBetweenOrderByStartAsc(Coach coach, LocalDateTime from, LocalDateTime to);

    List<ClassSession> findByStatusAndStartBetween(SessionStatus status, LocalDateTime from, LocalDateTime to);
}
