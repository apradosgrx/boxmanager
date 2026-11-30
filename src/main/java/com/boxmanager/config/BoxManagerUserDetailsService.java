package com.boxmanager.config;

import com.boxmanager.repository.PersonRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

/**
 * Loads people (clients and staff) for login (web form and API HTTP Basic). Spring Security compares the typed
 * password with the stored BCrypt hash using the PasswordEncoder bean from {@link AppConfig}.
 */
@Component
public class BoxManagerUserDetailsService implements UserDetailsService {

    private final PersonRepository users;

    public BoxManagerUserDetailsService(PersonRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return users.findByUsernameIgnoreCase(username)
                .filter(person -> person.hasLogin())
                .map(BoxManagerUserDetails::from)
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user: " + username));
    }
}
