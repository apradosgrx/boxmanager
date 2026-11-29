package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UserNotFoundException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Role;
import com.boxmanager.repository.AppUserRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * Staff users (SYS_ADMIN only): list them and change their role. Every role change is audited.
 * An admin cannot change their own role, so there is always at least one SYS_ADMIN left.
 */
@Service
@Transactional
public class UserService {

    private final AppUserRepository users;
    private final AuditService audit;
    private final AccessControl access;

    public UserService(AppUserRepository users, AuditService audit, AccessControl access) {
        this.users = users;
        this.audit = audit;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<AppUser> list(Long actorId) {
        access.require(actorId, Role.SYS_ADMIN);
        return users.findAll(Sort.by("username"));
    }

    public AppUser changeRole(Long actorId, Long userId, Role newRole) {
        AppUser actor = access.require(actorId, Role.SYS_ADMIN);
        if (newRole == null) {
            throw new InvalidRequestException("A role is required");
        }
        if (Objects.equals(userId, actorId)) {
            throw new InvalidRequestException("You cannot change your own role");
        }
        AppUser user = users.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found: " + userId));
        Role oldRole = user.getRole();
        if (oldRole == newRole) {
            throw new InvalidRequestException(user.getUsername() + " already has the role " + newRole);
        }
        user.changeRole(newRole);
        AppUser saved = users.save(user);
        audit.record(actor.getUsername(), "USER_ROLE_CHANGED", "User " + user.getUsername(),
                oldRole.name(), newRole.name());
        return saved;
    }
}
