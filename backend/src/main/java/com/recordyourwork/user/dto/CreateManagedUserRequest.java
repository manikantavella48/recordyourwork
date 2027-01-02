package com.recordyourwork.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateManagedUserRequest(
        @Size(max = 60, message = "Employee ID must be at most 60 characters")
        String employeeId,
        @NotBlank(message = "Full name is required")
        @Size(max = 120, message = "Full name must be at most 120 characters")
        String fullName,
        @NotBlank(message = "Email is required")
        @Email(message = "Valid email address is required")
        @Size(max = 180)
        String email,
        @Size(max = 30)
        String mobileNumber,
        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,
        @NotBlank(message = "Role is required")
        String role,
        Long departmentId,
        @Size(max = 120)
        String designation,
        LocalDate dateOfJoining,
        String status,
        Boolean allowUnassignedException,
        String exceptionReason
) {
}
