package com.boxmanager.repository;

import com.boxmanager.model.PasswordResetToken;
import com.boxmanager.model.Person;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByToken(String token);

    List<PasswordResetToken> findByPersonAndUsedFalse(Person person);
}
