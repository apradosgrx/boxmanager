package com.boxmanager.config;

import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.util.Collection;
import java.util.List;

/**
 * The logged-in user as Spring Security sees it. It keeps the Person id so the web layer can pass
 * it to the services (instead of the X-User-Id header) and the role as authority ROLE_&lt;role&gt;.
 */
public class BoxManagerUserDetails implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String username;
    private final String displayName;
    private final Role role;
    private String passwordHash;

    public BoxManagerUserDetails(Long id, String username, String displayName, Role role, String passwordHash) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.passwordHash = passwordHash;
    }

    public static BoxManagerUserDetails from(Person person) {
        return new BoxManagerUserDetails(person.getId(), person.getUsername(), person.getFullName(), person.getRole(),
                person.getPasswordHash());
    }

    public Long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Role getRole() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    /** Called by Spring Security after login so the hash does not stay in the session. */
    @Override
    public void eraseCredentials() {
        this.passwordHash = null;
    }
}
