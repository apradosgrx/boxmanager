package com.boxmanager.repository;

import com.boxmanager.model.Person;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** Every person (clients and staff). Used for login and for the admin's Users page. */
public interface PersonRepository extends JpaRepository<Person, Long> {

    Optional<Person> findByUsername(String username);

    boolean existsByUsername(String username);

    /** Logins are not case sensitive: a client types Laura@Example.com or laura@example.com. */
    Optional<Person> findByUsernameIgnoreCase(String username);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    /**
     * Changes the kind of a staff member (the role is the class, stored in the {@code person_type} column of the
     * shared table). A native update is needed because JPA cannot turn one entity class into another.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update people set person_type = :type, specialty = :specialty where id = :id", nativeQuery = true)
    int changeType(@Param("id") Long id, @Param("type") String type, @Param("specialty") String specialty);
}
