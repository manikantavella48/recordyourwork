package com.recordyourwork.sync.dto;

import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.notes.dto.NoteResponse;
import java.time.Instant;
import java.util.List;

public record SyncPullResponse(
        Instant serverTime,
        List<ActivityResponse> activities,
        List<NoteResponse> notes
) {
}
