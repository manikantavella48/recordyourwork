package com.recordyourwork.sync.dto;

import java.time.Instant;
import java.util.List;

public record SyncPushResponse(
        Instant serverTime,
        List<SyncOperationResultDto> results
) {
}
