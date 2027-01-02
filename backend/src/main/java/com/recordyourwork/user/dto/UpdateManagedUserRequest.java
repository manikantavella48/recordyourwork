package com.recordyourwork.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record UpdateManagedUserRequest(
        @Size(max = 60)
        String employeeId,
        @Size(min = 1, max = 120)
        String fullName,
        @Email(message = "Valid email address is required")
        @Size(max = 180)
        String email,
        @Size(max = 30)
        String mobileNumber,
        String role,
        Long departmentId,
        @Size(max = 120)
        String designation,
        LocalDate dateOfJoining,
        String status
) {
}
