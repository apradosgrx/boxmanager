package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.exception.UserNotFoundException;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.NotificationLogRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.unlimited;
import static com.boxmanager.service.Fixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long OTHER_USER_ID = 7L;

    @Mock private PersonRepository users;
    @Mock private BookingRepository bookings;
    @Mock private com.boxmanager.repository.ClassSessionRepository sessions;
    @Mock private InvoiceRepository invoices;
    @Mock private PerformanceRecordRepository records;
    @Mock private NotificationLogRepository notifications;
    @Mock private BookingService bookingService;
    @Mock private AuditService audit;

    private UserService service() {
        return new UserService(users, bookings, sessions, invoices, records, notifications, bookingService, audit,
                new AccessControl(users));
    }

    @Test
    void updateDetails_byAdmin_changesDetailsAndWritesAudit() {
        // Arrange
        Long admin = actingAs(users, Role.SYS_ADMIN);
        Person reception = user(Role.RECEPTIONIST);
        doReturn(Optional.of(reception)).when(users).findById(OTHER_USER_ID);
        when(users.save(any(Person.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        Person changed = service().updateDetails(admin, OTHER_USER_ID, " Rita ", "Reyes", "rita@boxmanager.test", "");

        // Assert: trimmed, blank phone becomes null, the audit shows before and after
        assertThat(changed.getFullName()).isEqualTo("Rita Reyes");
        assertThat(changed.getPhone()).isNull();
        verify(audit).record("sys_admin", "USER_UPDATED", "User receptionist",
                "Receptionist Test, receptionist@boxmanager.test", "Rita Reyes, rita@boxmanager.test");
    }

    @Test
    void updateDetails_byFinance_throwsUnauthorized() {
        Long finance = actingAs(users, Role.FINANCE);

        assertThrows(UnauthorizedActionException.class,
                () -> service().updateDetails(finance, OTHER_USER_ID, "A", "B", "a@b.test", null));
        verify(users, never()).save(any());
    }

    @Test
    void updateDetails_unknownUser_throwsUserNotFound() {
        Long admin = actingAs(users, Role.SYS_ADMIN);

        assertThrows(UserNotFoundException.class,
                () -> service().updateDetails(admin, 404L, "A", "B", "a@b.test", null));
    }

    @Test
    void listUsers_byReceptionist_throwsUnauthorized() {
        Long reception = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () -> service().list(reception));
    }

    @Test
    void deleteClient_withOutstandingBalance_throwsInvalidRequest() {
        // Arrange: Luis has an unpaid 90 EUR invoice
        Long admin = actingAs(users, Role.SYS_ADMIN);
        Member luis = member("Luis", unlimited());
        doReturn(Optional.of(luis)).when(users).findById(OTHER_USER_ID);
        Invoice unpaid = new Invoice("INV-00001", luis, new BigDecimal("90.00"), TODAY, TODAY.plusDays(14));
        when(invoices.findByMemberOrderByIssueDateDesc(luis)).thenReturn(List.of(unpaid));

        // Act + Assert
        assertThrows(InvalidRequestException.class, () -> service().deleteUser(admin, OTHER_USER_ID));
        verify(users, never()).delete(any());
    }

    @Test
    void deleteClient_withNothingOwed_freesTheirSpotsDeletesThemAndWritesAudit() {
        // Arrange
        Long admin = actingAs(users, Role.SYS_ADMIN);
        Member luis = member("Luis", unlimited());
        doReturn(Optional.of(luis)).when(users).findById(OTHER_USER_ID);
        when(invoices.findByMemberOrderByIssueDateDesc(luis)).thenReturn(List.of());

        // Act
        service().deleteUser(admin, OTHER_USER_ID);

        // Assert
        verify(bookingService).releaseAllFor(luis);
        verify(users).delete(luis);
        verify(audit).record(any(), org.mockito.ArgumentMatchers.eq("CLIENT_DELETED"), any(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void deleteClient_theAdminHimself_orAnotherAdmin_isRefused() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        doReturn(Optional.of(user(Role.SYS_ADMIN))).when(users).findById(OTHER_USER_ID);

        assertThrows(UnauthorizedActionException.class, () -> service().deleteUser(admin, OTHER_USER_ID));
        assertThrows(UnauthorizedActionException.class, () -> service().deleteUser(admin, Fixtures.ACTOR_ID));
        verify(users, never()).delete(any());
    }

    @Test
    void outstandingByClient_addsUpOnlyWhatIsStillOwed() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        Member luis = member("Luis", unlimited());
        Member eva = member("Eva", unlimited());
        Invoice owed1 = new Invoice("INV-00001", luis, new BigDecimal("90.00"), TODAY, TODAY.plusDays(14));
        Invoice owed2 = new Invoice("INV-00002", luis, new BigDecimal("5.00"), TODAY, TODAY.plusDays(14));
        Invoice paid = new Invoice("INV-00003", eva, new BigDecimal("20.00"), TODAY, TODAY.plusDays(14));
        paid.recordPayment(new BigDecimal("20.00"), TODAY);
        when(invoices.findAll()).thenReturn(List.of(owed1, owed2, paid));

        var owed = service().outstandingByClient(admin);

        assertThat(owed).hasSize(1);
        assertThat(owed.values().iterator().next()).isEqualByComparingTo("95.00");
    }

    @Test
    void outstandingByClient_byReceptionist_throwsUnauthorized() {
        Long reception = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () -> service().outstandingByClient(reception));
    }

    // ---------- deleting staff, changing roles ----------

    private com.boxmanager.model.Person withId(com.boxmanager.model.Person person, Long id) {
        org.springframework.test.util.ReflectionTestUtils.setField(person, "id", id);
        return person;
    }

    @Test
    void deleteUser_aStaffMemberWithoutHistory_isDeletedAndAudited() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person finance = withId(user(Role.FINANCE), OTHER_USER_ID);
        doReturn(Optional.of(finance)).when(users).findById(OTHER_USER_ID);

        service().deleteUser(admin, OTHER_USER_ID);

        verify(users).delete(finance);
        verify(audit).record(any(), org.mockito.ArgumentMatchers.eq("STAFF_DELETED"), any(), any(), org.mockito.ArgumentMatchers.isNull());
    }

    @Test
    void deleteUser_aCoachWhoTaughtOrRecorded_isRefusedBecauseTheHistoryBelongsToTheGym() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person coach = withId(user(Role.HYROX_COACH), OTHER_USER_ID);
        doReturn(Optional.of(coach)).when(users).findById(OTHER_USER_ID);
        when(sessions.existsByCoach((com.boxmanager.model.Coach) coach)).thenReturn(true);

        assertThrows(InvalidRequestException.class, () -> service().deleteUser(admin, OTHER_USER_ID));
        verify(users, never()).delete(any());
    }

    @Test
    void deleteUser_aCoachWhoOnlyRecordedResults_isAlsoRefused() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person coach = withId(user(Role.STRENGTH_COACH), OTHER_USER_ID);
        doReturn(Optional.of(coach)).when(users).findById(OTHER_USER_ID);
        when(records.existsByCoach((com.boxmanager.model.Coach) coach)).thenReturn(true);

        assertThrows(InvalidRequestException.class, () -> service().deleteUser(admin, OTHER_USER_ID));
    }

    @Test
    void deleteUser_aCoachWithNoHistory_isDeleted() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person coach = withId(user(Role.HYROX_COACH), OTHER_USER_ID);
        doReturn(Optional.of(coach)).when(users).findById(OTHER_USER_ID);

        service().deleteUser(admin, OTHER_USER_ID);

        verify(users).delete(coach);
    }

    @Test
    void deleteUser_byAReceptionist_throwsUnauthorized() {
        Long reception = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () -> service().deleteUser(reception, OTHER_USER_ID));
    }

    @Test
    void changeStaffRole_receptionistToFinance_changesTheKindAndAudits() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person reception = withId(user(Role.RECEPTIONIST), OTHER_USER_ID);
        doReturn(Optional.of(reception)).when(users).findById(OTHER_USER_ID);

        service().changeStaffRole(admin, OTHER_USER_ID, Role.FINANCE);

        verify(users).changeType(OTHER_USER_ID, "FINANCE", null);
        verify(audit).record("sys_admin", "USER_ROLE_CHANGED", "User receptionist", "RECEPTIONIST", "FINANCE");
    }

    @Test
    void changeStaffRole_toACoach_alsoSetsTheSpecialty() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        doReturn(Optional.of(withId(user(Role.RECEPTIONIST), OTHER_USER_ID))).when(users).findById(OTHER_USER_ID);

        service().changeStaffRole(admin, OTHER_USER_ID, Role.HYROX_COACH);
        service().changeStaffRole(admin, OTHER_USER_ID, Role.STRENGTH_COACH);

        verify(users).changeType(OTHER_USER_ID, "COACH", "HYROX");
        verify(users).changeType(OTHER_USER_ID, "COACH", "STRENGTH");
    }

    @Test
    void changeStaffRole_ownRole_aClient_theSameRole_orANonStaffRole_areRefused() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        withId(user(Role.SYS_ADMIN), Fixtures.ACTOR_ID);
        doReturn(Optional.of(withId(user(Role.RECEPTIONIST), OTHER_USER_ID))).when(users).findById(OTHER_USER_ID);
        doReturn(Optional.of(withId(user(Role.CLIENT), 8L))).when(users).findById(8L);

        assertThrows(InvalidRequestException.class, () -> service().changeStaffRole(admin, 8L, Role.FINANCE));
        assertThrows(InvalidRequestException.class, () -> service().changeStaffRole(admin, OTHER_USER_ID, Role.RECEPTIONIST));
        assertThrows(InvalidRequestException.class, () -> service().changeStaffRole(admin, OTHER_USER_ID, Role.CLIENT));
        assertThrows(InvalidRequestException.class, () -> service().changeStaffRole(admin, OTHER_USER_ID, null));
        verify(users, never()).changeType(any(), any(), any());
    }

    @Test
    void changeStaffRole_ownRole_isRefused() {
        com.boxmanager.model.Person adminPerson = withId(user(Role.SYS_ADMIN), Fixtures.ACTOR_ID);
        when(users.findById(Fixtures.ACTOR_ID)).thenReturn(Optional.of(adminPerson));

        assertThrows(InvalidRequestException.class,
                () -> service().changeStaffRole(Fixtures.ACTOR_ID, Fixtures.ACTOR_ID, Role.FINANCE));
        verify(users, never()).changeType(any(), any(), any());
    }

    @Test
    void changeStaffRole_aCoachWithHistory_staysACoach() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person coach = withId(user(Role.HYROX_COACH), OTHER_USER_ID);
        doReturn(Optional.of(coach)).when(users).findById(OTHER_USER_ID);
        when(sessions.existsByCoach((com.boxmanager.model.Coach) coach)).thenReturn(true);

        assertThrows(InvalidRequestException.class, () -> service().changeStaffRole(admin, OTHER_USER_ID, Role.STRENGTH_COACH));
        assertThrows(InvalidRequestException.class, () -> service().changeStaffRole(admin, OTHER_USER_ID, Role.FINANCE));
        verify(users, never()).changeType(any(), any(), any());
    }

    @Test
    void changeStaffRole_byFinance_throwsUnauthorized() {
        Long finance = actingAs(users, Role.FINANCE);

        assertThrows(UnauthorizedActionException.class, () -> service().changeStaffRole(finance, OTHER_USER_ID, Role.RECEPTIONIST));
    }

    @Test
    void coachesWithHistory_listsOnlyCoachesWhoTaughtOrRecorded() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        com.boxmanager.model.Person busy = withId(user(Role.HYROX_COACH), 21L);
        com.boxmanager.model.Person idle = withId(user(Role.STRENGTH_COACH), 22L);
        when(users.findAll()).thenReturn(java.util.List.of(busy, idle, withId(user(Role.FINANCE), 23L)));
        when(sessions.existsByCoach((com.boxmanager.model.Coach) busy)).thenReturn(true);

        assertThat(service().coachesWithHistory(admin)).containsExactly(21L);
    }
}
