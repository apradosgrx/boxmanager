package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.ChangeRoleRequest;
import com.boxmanager.dto.UserResponse;
import com.boxmanager.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
    @Operation(summary = "List staff users (SYS_ADMIN)")
    public List<UserResponse> list(@ActingUser Long actorId) {
        return userService.list(actorId).stream().map(UserResponse::from).toList();
    }

    @PutMapping("/{id}/role")
    @Operation(summary = "Change a user's role (SYS_ADMIN; not your own role); audited")
    public UserResponse changeRole(@ActingUser Long actorId, @PathVariable Long id,
                                   @Valid @RequestBody ChangeRoleRequest request) {
        return UserResponse.from(userService.changeRole(actorId, id, request.role()));
    }
}
