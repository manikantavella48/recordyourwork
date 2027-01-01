package com.recordyourwork.notes.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NoteRequest(
        @Size(max = 36)
        String noteUuid,

        @Size(max = 200, message = "Note title must not exceed 200 characters")
        String noteTitle,

        @NotBlank(message = "Note content is required")
        String noteContent,

        Long version
) {
}
