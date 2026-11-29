package com.boxmanager.config;

import com.boxmanager.repository.AppUserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

/**
 * Loads staff users for login (web form and API HTTP Basic). Spring Security compares the typed
 * password with the stored BCrypt hash using the PasswordEncoder bean from {@link AppConfig}.
 */
@Component
public class BoxManagerUserDetailsService implements UserDetailsService {

    private final AppUserRepository users;

    public BoxManagerUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return users.findByUsername(username)
                .map(BoxManagerUserDetails::from)
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user: " + username));
    }
}
