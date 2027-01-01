package com.recordyourwork.app.models;

import java.util.List;

public final class SyncDtos {

    private SyncDtos() {
    }

    public static class SyncOperationDto {
        public String clientOperationId;
        public String entityType;
        public String operation;
        public String recordUuid;
        public Long baseVersion;
        public Long activityId;
        public String activityUuid;
        public ActivityDtos.ActivityRequest activity;
        public ActivityDtos.NoteRequest note;
    }

    public static class SyncPushRequest {
        public List<SyncOperationDto> operations;

        public SyncPushRequest(List<SyncOperationDto> operations) {
            this.operations = operations;
        }
    }

    public static class SyncOperationResultDto {
        public String clientOperationId;
        public String recordUuid;
        public String entityType;
        public String syncStatus;
        public Long serverVersion;
        public String message;
    }

    public static class SyncPushResponse {
        public String serverTime;
        public List<SyncOperationResultDto> results;
    }

    public static class SyncPullResponse {
        public String serverTime;
        public List<ActivityDtos.ActivityResponse> activities;
        public List<ActivityDtos.NoteResponse> notes;
    }
}
