package com.recordyourwork.notes.dto;

import java.time.Instant;

public record NoteResponse(
        Long noteId,
        String noteUuid,
        Long activityId,
        Long userId,
        String noteTitle,
        String noteContent,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt
) {
}
