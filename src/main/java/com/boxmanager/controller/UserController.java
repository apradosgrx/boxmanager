package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.ChangeRoleRequest;
import com.boxmanager.dto.UpdateUserRequest;
import com.boxmanager.dto.UserResponse;
import com.boxmanager.service.CoachHistory;
import com.boxmanager.service.CoachHistoryService;
import com.boxmanager.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@Tag(name = "Users")
public class UserController {

    private final UserService userService;
    private final CoachHistoryService coachHistoryService;

    public UserController(UserService userService, CoachHistoryService coachHistoryService) {
        this.userService = userService;
        this.coachHistoryService = coachHistoryService;
    }

    @GetMapping
    @Operation(summary = "List all users: clients and staff (SYS_ADMIN)")
    public List<UserResponse> list(@ActingUser Long actorId) {
        return userService.list(actorId).stream().map(UserResponse::from).toList();
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a user's name and contact details (SYS_ADMIN); audited")
    public UserResponse update(@ActingUser Long actorId, @PathVariable Long id,
                               @Valid @RequestBody UpdateUserRequest request) {
        return UserResponse.from(userService.updateDetails(actorId, id, request.firstName(), request.lastName(),
                request.email(), request.phone()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a client or a staff member (SYS_ADMIN; never an administrator; nothing owed; "
            + "a coach with history stays); audited")
    public void delete(@ActingUser Long actorId, @PathVariable Long id) {
        userService.deleteUser(actorId, id);
    }

    @PutMapping("/{id}/role")
    @Operation(summary = "Give a staff member another role (SYS_ADMIN; not your own; a coach with history stays a coach); audited")
    public UserResponse changeRole(@ActingUser Long actorId, @PathVariable Long id,
                                   @Valid @RequestBody ChangeRoleRequest request) {
        return UserResponse.from(userService.changeStaffRole(actorId, id, request.role()));
    }

    @GetMapping("/{id}/coach-history")
    @Operation(summary = "How a coach has been doing: classes, attendance, fill rate, cancellations (SYS_ADMIN)")
    public CoachHistory coachHistory(@ActingUser Long actorId, @PathVariable Long id) {
        return coachHistoryService.historyOf(actorId, id);
    }
}
