package com.recordyourwork.sync.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record SyncPushRequest(
        @NotNull(message = "operations list is required")
        List<@Valid SyncOperationDto> operations
) {
}
