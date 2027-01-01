package com.recordyourwork.sync.dto;

import com.recordyourwork.activity.dto.ActivityRequest;
import com.recordyourwork.notes.dto.NoteRequest;
import jakarta.validation.constraints.NotBlank;

public record SyncOperationDto(
        @NotBlank(message = "clientOperationId is required")
        String clientOperationId,

        @NotBlank(message = "entityType is required")
        String entityType,

        @NotBlank(message = "operation is required")
        String operation,

        String recordUuid,

        Long baseVersion,

        Long activityId,

        String activityUuid,

        ActivityRequest activity,

        NoteRequest note
) {
}
