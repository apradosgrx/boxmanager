package com.boxmanager.dto;

import com.boxmanager.model.Coach;
import com.boxmanager.model.Specialty;

public record CoachResponse(Long id, String fullName, String email, Specialty specialty) {

    public static CoachResponse from(Coach coach) {
        return new CoachResponse(coach.getId(), coach.getFullName(), coach.getEmail(), coach.getSpecialty());
    }
}
