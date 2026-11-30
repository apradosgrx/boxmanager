package com.boxmanager.repository;

import com.boxmanager.model.Person;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** Every person (clients and staff). Used for login and for the admin's Users page. */
public interface PersonRepository extends JpaRepository<Person, Long> {

    Optional<Person> findByUsername(String username);

    boolean existsByUsername(String username);

    /** Logins are not case sensitive: a client types Laura@Example.com or laura@example.com. */
    Optional<Person> findByUsernameIgnoreCase(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);
}
