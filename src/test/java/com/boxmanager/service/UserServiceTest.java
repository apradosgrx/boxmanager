package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.exception.UserNotFoundException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Role;
import com.boxmanager.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static com.boxmanager.service.Fixtures.ACTOR_ID;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long OTHER_USER_ID = 7L;

    @Mock private AppUserRepository users;
    @Mock private AuditService audit;

    private UserService service() {
        return new UserService(users, audit, new AccessControl(users));
    }

    @Test
    void changeRole_byAdmin_changesRoleAndWritesAudit() {
        // Arrange
        Long admin = actingAs(users, Role.SYS_ADMIN);
        AppUser reception = user(Role.RECEPTIONIST);
        doReturn(Optional.of(reception)).when(users).findById(OTHER_USER_ID);
        when(users.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        AppUser changed = service().changeRole(admin, OTHER_USER_ID, Role.FINANCE);

        // Assert
        assertThat(changed.getRole()).isEqualTo(Role.FINANCE);
        verify(audit).record("sys_admin", "USER_ROLE_CHANGED", "User receptionist", "RECEPTIONIST", "FINANCE");
    }

    @Test
    void changeRole_byFinance_throwsUnauthorized() {
        Long finance = actingAs(users, Role.FINANCE);

        assertThrows(UnauthorizedActionException.class,
                () -> service().changeRole(finance, OTHER_USER_ID, Role.SYS_ADMIN));
        verify(users, never()).save(any());
    }

    @Test
    void changeRole_ownRole_throwsInvalidRequest() {
        Long admin = actingAs(users, Role.SYS_ADMIN);

        assertThrows(InvalidRequestException.class, () -> service().changeRole(admin, ACTOR_ID, Role.FINANCE));
        verify(audit, never()).record(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void changeRole_sameRole_throwsInvalidRequest() {
        Long admin = actingAs(users, Role.SYS_ADMIN);
        doReturn(Optional.of(user(Role.FINANCE))).when(users).findById(OTHER_USER_ID);

        assertThrows(InvalidRequestException.class,
                () -> service().changeRole(admin, OTHER_USER_ID, Role.FINANCE));
    }

    @Test
    void changeRole_unknownUser_throwsUserNotFound() {
        Long admin = actingAs(users, Role.SYS_ADMIN);

        assertThrows(UserNotFoundException.class, () -> service().changeRole(admin, 404L, Role.FINANCE));
    }

    @Test
    void listUsers_byReceptionist_throwsUnauthorized() {
        Long reception = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () -> service().list(reception));
    }
}
