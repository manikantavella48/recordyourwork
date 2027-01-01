package com.recordyourwork.sync.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SyncOperationResultDto(
        String clientOperationId,
        String recordUuid,
        String entityType,
        String syncStatus,
        Long serverVersion,
        String message,
        Object serverRecord
) {
}
