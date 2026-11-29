package com.boxmanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingTest {

    private final LocalDateTime now = LocalDateTime.of(2026, 6, 14, 8, 0);
    private final Member member = new Member("Luis", "Diaz", "luis@boxmanager.test", null);
    private final ClassSession session = new ClassSession(Specialty.STRENGTH,
            new Coach("Mo", "Lee", "mo@boxmanager.test", null, Specialty.STRENGTH),
            "Room B", LocalDateTime.of(2026, 6, 15, 18, 0), 60, 10);

    @Test
    void promoteFromWaitlist_waitlistedBecomesBookedAndLosesPosition() {
        Booking booking = Booking.waitlisted(member, session, 2, now);

        booking.promoteFromWaitlist();

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(booking.getWaitlistPosition()).isNull();
    }

    @Test
    void promoteFromWaitlist_onConfirmedBooking_throws() {
        Booking booking = Booking.confirmed(member, session, now);

        assertThatThrownBy(booking::promoteFromWaitlist).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void markAttended_cancelledBooking_throws() {
        Booking booking = Booking.confirmed(member, session, now);
        booking.cancel();

        assertThatThrownBy(booking::markAttended).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void markNoShow_bookedBooking_setsNoShow() {
        Booking booking = Booking.confirmed(member, session, now);

        booking.markNoShow();

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
    }

    @Test
    void cancel_alreadyAttended_throws() {
        Booking booking = Booking.confirmed(member, session, now);
        booking.markAttended();

        assertThatThrownBy(booking::cancel).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void waitlisted_positionZero_throws() {
        assertThatThrownBy(() -> Booking.waitlisted(member, session, 0, now))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void coachCanTeach_onlyOwnSpecialty() {
        Coach hyrox = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);

        assertThat(hyrox.canTeach(Specialty.HYROX)).isTrue();
        assertThat(hyrox.canTeach(Specialty.STRENGTH)).isFalse();
    }

    @Test
    void member_fullName_joinsFirstAndLastName() {
        assertThat(member.getFullName()).isEqualTo("Luis Diaz");
    }

    @Test
    void member_assignMemberCode_formatsWithPaddedSequence() {
        Member member = new Member("Eva", "Park", "eva@boxmanager.test", null);

        member.assignMemberCode(1);

        assertThat(member.getMemberCode()).isEqualTo("MEM-0001");
        assertThat(member.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void member_assignMemberCodeTwice_throws() {
        Member member = new Member("Eva", "Park", "eva@boxmanager.test", null);
        member.assignMemberCode(1);

        assertThatThrownBy(() -> member.assignMemberCode(2)).isInstanceOf(IllegalStateException.class);
    }
}
