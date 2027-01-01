package com.recordyourwork.notes.dto;

import java.time.Instant;
import java.time.LocalDate;

public record NoteOverviewDto(
        Long noteId,
        String noteUuid,
        Long activityId,
        String activityTitle,
        LocalDate activityDate,
        String noteTitle,
        String noteContent,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
