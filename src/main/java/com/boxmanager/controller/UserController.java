package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.UpdateUserRequest;
import com.boxmanager.dto.UserResponse;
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

    public UserController(UserService userService) {
        this.userService = userService;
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
    @Operation(summary = "Delete a client (SYS_ADMIN; clients only, nothing owed); audited")
    public void delete(@ActingUser Long actorId, @PathVariable Long id) {
        userService.deleteClient(actorId, id);
    }
}
