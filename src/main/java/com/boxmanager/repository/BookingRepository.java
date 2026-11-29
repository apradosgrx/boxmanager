package com.boxmanager.repository;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    List<Booking> findBySessionAndStatusOrderByWaitlistPositionAsc(ClassSession session, BookingStatus status);

    List<Booking> findBySessionAndStatus(ClassSession session, BookingStatus status);

    List<Booking> findBySession(ClassSession session);

    List<Booking> findBySessionAndMemberAndStatusIn(ClassSession session, Member member,
                                                    Collection<BookingStatus> statuses);

    long countBySessionAndStatus(ClassSession session, BookingStatus status);

    List<Booking> findByMemberOrderByBookedAtDesc(Member member);

    List<Booking> findByStatusIn(Collection<BookingStatus> statuses);
}
