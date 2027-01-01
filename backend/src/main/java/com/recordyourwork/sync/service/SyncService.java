package com.recordyourwork.sync.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.recordyourwork.activity.dto.ActivityRequest;
import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.mapper.ActivityMapper;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.activity.service.ActivityService;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.notes.dto.NoteRequest;
import com.recordyourwork.notes.dto.NoteResponse;
import com.recordyourwork.notes.entity.Note;
import com.recordyourwork.notes.repository.NoteRepository;
import com.recordyourwork.notes.service.NotesService;
import com.recordyourwork.sync.dto.SyncOperationDto;
import com.recordyourwork.sync.dto.SyncOperationResultDto;
import com.recordyourwork.sync.dto.SyncPullResponse;
import com.recordyourwork.sync.dto.SyncPushRequest;
import com.recordyourwork.sync.dto.SyncPushResponse;
import com.recordyourwork.sync.entity.SyncLog;
import com.recordyourwork.sync.repository.SyncLogRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SyncService {

    private final ActivityRepository activityRepository;
    private final ActivityService activityService;
    private final ActivityMapper activityMapper;
    private final NoteRepository noteRepository;
    private final NotesService notesService;
    private final SyncLogRepository syncLogRepository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNewTx;

    public SyncService(
            ActivityRepository activityRepository,
            ActivityService activityService,
            ActivityMapper activityMapper,
            NoteRepository noteRepository,
            NotesService notesService,
            SyncLogRepository syncLogRepository,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.activityRepository = activityRepository;
        this.activityService = activityService;
        this.activityMapper = activityMapper;
        this.noteRepository = noteRepository;
        this.notesService = notesService;
        this.syncLogRepository = syncLogRepository;
        this.objectMapper = objectMapper;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public SyncPushResponse push(Long userId, SyncPushRequest request) {
        List<SyncOperationResultDto> results = new ArrayList<>(request.operations().size());
        for (SyncOperationDto op : request.operations()) {
            SyncOperationResultDto result = processWithIsolation(userId, op);
            results.add(result);
        }
        return new SyncPushResponse(Instant.now(), results);
    }

    @Transactional(readOnly = true)
    public SyncPullResponse pull(Long userId, Instant since) {
        Map<Long, Category> categories = activityMapper.preloadCategories(userId);
        List<ActivityResponse> activities = activityRepository.findChangedSince(userId, since).stream()
                .map(a -> activityMapper.toResponse(a, categories))
                .toList();
        List<NoteResponse> notes = noteRepository.findChangedSince(userId, since).stream()
                .map(notesService::toResponse)
                .toList();
        return new SyncPullResponse(Instant.now(), activities, notes);
    }

    private SyncOperationResultDto processWithIsolation(Long userId, SyncOperationDto op) {
        Optional<SyncLog> existingLog = syncLogRepository.findByUserIdAndClientOperationId(
                userId, op.clientOperationId());
        if (existingLog.isPresent()) {
            SyncLog prior = existingLog.get();
            return new SyncOperationResultDto(
                    prior.getClientOperationId(),
                    prior.getRecordUuid(),
                    prior.getEntityType(),
                    prior.getSyncStatus(),
                    prior.getServerVersion(),
                    "Already processed (idempotent replay)",
                    deserializePayload(prior.getResponsePayload())
            );
        }

        try {
            SyncOperationResultDto result = requiresNewTx.execute(status -> executeSingleOperation(userId, op));
            if (result != null && "SYNCED".equals(result.syncStatus())) {
                saveSyncLog(userId, op, result);
            }
            return result;
        } catch (ConflictException ex) {
            Object serverRecord = null;
            Long serverVersion = null;
            if (ex.getDetails() instanceof Map<?, ?> detailsMap) {
                serverRecord = detailsMap.get("serverRecord");
                Object ver = detailsMap.get("serverVersion");
                if (ver instanceof Number n) {
                    serverVersion = n.longValue();
                }
            }
            return new SyncOperationResultDto(
                    op.clientOperationId(),
                    op.recordUuid(),
                    op.entityType(),
                    "CONFLICT",
                    serverVersion,
                    ex.getMessage(),
                    serverRecord != null ? serverRecord : ex.getDetails()
            );
        } catch (RuntimeException ex) {
            return new SyncOperationResultDto(
                    op.clientOperationId(),
                    op.recordUuid(),
                    op.entityType(),
                    "SYNC_FAILED",
                    null,
                    ex.getMessage(),
                    null
            );
        }
    }

    private SyncOperationResultDto executeSingleOperation(Long userId, SyncOperationDto op) {
        String entityType = op.entityType().trim().toUpperCase(Locale.ROOT);
        String operation = op.operation().trim().toUpperCase(Locale.ROOT);

        return switch (entityType) {
            case "ACTIVITY" -> handleActivityOp(userId, op, operation);
            case "NOTE" -> handleNoteOp(userId, op, operation);
            default -> throw new BadRequestException("Unsupported sync entityType: " + op.entityType());
        };
    }

    private SyncOperationResultDto handleActivityOp(Long userId, SyncOperationDto op, String operation) {
        String uuid = resolveUuid(op.recordUuid(), op.activity() != null ? op.activity().activityUuid() : null);

        switch (operation) {
            case "CREATE" -> {
                ActivityRequest req = op.activity();
                if (req == null) {
                    throw new BadRequestException("Activity payload is required for CREATE");
                }
                ActivityRequest enriched = new ActivityRequest(
                        uuid,
                        req.title(),
                        req.description(),
                        req.activityDate(),
                        req.startTime(),
                        req.endTime(),
                        req.categoryId(),
                        req.priority(),
                        req.status(),
                        req.completionPercentage(),
                        req.actualStart(),
                        req.actualEnd(),
                        req.remarks(),
                        req.version(),
                        op.clientOperationId()
                );
                ActivityResponse created = activityService.createActivity(userId, enriched, op.clientOperationId());
                return new SyncOperationResultDto(
                        op.clientOperationId(),
                        created.activityUuid(),
                        "ACTIVITY",
                        "SYNCED",
                        created.version(),
                        "Activity created",
                        created
                );
            }
            case "UPDATE" -> {
                ActivityRequest req = op.activity();
                if (req == null) {
                    throw new BadRequestException("Activity payload is required for UPDATE");
                }
                Activity existing = activityRepository.findByActivityUuidAndUserId(uuid, userId)
                        .orElseThrow(() -> new ResourceNotFoundException("Activity not found for UUID " + uuid));
                if (existing.getDeletedAt() != null) {
                    throw new ConflictException(
                            "Activity was deleted on server",
                            Map.of(
                                    "conflictType", "DELETED_ON_SERVER",
                                    "serverVersion", existing.getVersion(),
                                    "serverRecord", activityMapper.toResponse(
                                            existing, activityMapper.preloadCategories(userId))
                            )
                    );
                }

                Long expectedVersion = op.baseVersion() != null ? op.baseVersion() : req.version();
                ActivityRequest versionedReq = new ActivityRequest(
                        uuid,
                        req.title(),
                        req.description(),
                        req.activityDate(),
                        req.startTime(),
                        req.endTime(),
                        req.categoryId(),
                        req.priority(),
                        req.status(),
                        req.completionPercentage(),
                        req.actualStart(),
                        req.actualEnd(),
                        req.remarks(),
                        expectedVersion,
                        op.clientOperationId()
                );
                ActivityResponse updated = activityService.updateActivity(
                        userId, existing.getActivityId(), versionedReq);
                return new SyncOperationResultDto(
                        op.clientOperationId(),
                        updated.activityUuid(),
                        "ACTIVITY",
                        "SYNCED",
                        updated.version(),
                        "Activity updated",
                        updated
                );
            }
            case "DELETE" -> {
                Activity existing = activityRepository.findByActivityUuidAndUserId(uuid, userId)
                        .orElseThrow(() -> new ResourceNotFoundException("Activity not found for UUID " + uuid));
                if (existing.getDeletedAt() == null) {
                    if (op.baseVersion() != null) {
                        activityService.assertVersionMatch(userId, existing, op.baseVersion());
                    }
                    activityService.deleteActivity(userId, existing.getActivityId());
                }
                return new SyncOperationResultDto(
                        op.clientOperationId(),
                        uuid,
                        "ACTIVITY",
                        "SYNCED",
                        existing.getVersion(),
                        "Activity deleted",
                        null
                );
            }
            default -> throw new BadRequestException("Unsupported sync operation: " + operation);
        }
    }

    private SyncOperationResultDto handleNoteOp(Long userId, SyncOperationDto op, String operation) {
        String uuid = resolveUuid(op.recordUuid(), op.note() != null ? op.note().noteUuid() : null);

        switch (operation) {
            case "CREATE" -> {
                NoteRequest req = op.note();
                if (req == null) {
                    throw new BadRequestException("Note payload is required for CREATE");
                }
                Long activityId = resolveTargetActivityId(userId, op.activityId(), op.activityUuid());
                NoteRequest enriched = new NoteRequest(uuid, req.noteTitle(), req.noteContent(), req.version());
                NoteResponse created = notesService.addNote(userId, activityId, enriched);
                return new SyncOperationResultDto(
                        op.clientOperationId(),
                        created.noteUuid(),
                        "NOTE",
                        "SYNCED",
                        created.version(),
                        "Note created",
                        created
                );
            }
            case "UPDATE" -> {
                NoteRequest req = op.note();
                if (req == null) {
                    throw new BadRequestException("Note payload is required for UPDATE");
                }
                Note existing = noteRepository.findByNoteUuidAndUserId(uuid, userId)
                        .orElseThrow(() -> new ResourceNotFoundException("Note not found for UUID " + uuid));
                if (existing.getDeletedAt() != null) {
                    throw new ConflictException(
                            "Note was deleted on server",
                            Map.of(
                                    "conflictType", "DELETED_ON_SERVER",
                                    "serverVersion", existing.getVersion(),
                                    "serverRecord", notesService.toResponse(existing)
                            )
                    );
                }
                Long expectedVersion = op.baseVersion() != null ? op.baseVersion() : req.version();
                NoteRequest versionedReq = new NoteRequest(uuid, req.noteTitle(), req.noteContent(), expectedVersion);
                NoteResponse updated = notesService.updateNote(userId, existing.getNoteId(), versionedReq);
                return new SyncOperationResultDto(
                        op.clientOperationId(),
                        updated.noteUuid(),
                        "NOTE",
                        "SYNCED",
                        updated.version(),
                        "Note updated",
                        updated
                );
            }
            case "DELETE" -> {
                Note existing = noteRepository.findByNoteUuidAndUserId(uuid, userId)
                        .orElseThrow(() -> new ResourceNotFoundException("Note not found for UUID " + uuid));
                if (existing.getDeletedAt() == null) {
                    if (op.baseVersion() != null && !op.baseVersion().equals(existing.getVersion())) {
                        throw new ConflictException(
                                "Note version conflict on delete",
                                Map.of(
                                        "conflictType", "VERSION_MISMATCH",
                                        "serverVersion", existing.getVersion(),
                                        "serverRecord", notesService.toResponse(existing)
                                )
                        );
                    }
                    notesService.deleteNote(userId, existing.getNoteId());
                }
                return new SyncOperationResultDto(
                        op.clientOperationId(),
                        uuid,
                        "NOTE",
                        "SYNCED",
                        existing.getVersion(),
                        "Note deleted",
                        null
                );
            }
            default -> throw new BadRequestException("Unsupported sync operation: " + operation);
        }
    }

    private Long resolveTargetActivityId(Long userId, Long activityId, String activityUuid) {
        if (activityId != null) {
            return activityId;
        }
        if (activityUuid != null && !activityUuid.isBlank()) {
            return activityRepository.findByActivityUuidAndUserId(activityUuid.trim(), userId)
                    .map(Activity::getActivityId)
                    .orElseThrow(() -> new ResourceNotFoundException("Target activity not found for UUID " + activityUuid));
        }
        throw new BadRequestException("activityId or activityUuid is required for note sync");
    }

    private String resolveUuid(String primary, String secondary) {
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }
        if (secondary != null && !secondary.isBlank()) {
            return secondary.trim();
        }
        return UUID.randomUUID().toString();
    }

    private void saveSyncLog(Long userId, SyncOperationDto op, SyncOperationResultDto result) {
        requiresNewTx.executeWithoutResult(status -> {
            if (syncLogRepository.findByUserIdAndClientOperationId(userId, op.clientOperationId()).isPresent()) {
                return;
            }
            SyncLog log = new SyncLog();
            log.setUserId(userId);
            log.setClientOperationId(op.clientOperationId());
            log.setRecordUuid(result.recordUuid() != null ? result.recordUuid() : UUID.randomUUID().toString());
            log.setEntityType(result.entityType());
            log.setOperation(op.operation().trim().toUpperCase(Locale.ROOT));
            log.setSyncStatus(result.syncStatus());
            log.setServerVersion(result.serverVersion());
            try {
                if (result.serverRecord() != null) {
                    log.setResponsePayload(objectMapper.writeValueAsString(result.serverRecord()));
                }
            } catch (JsonProcessingException ignored) {
                log.setResponsePayload(null);
            }
            syncLogRepository.save(log);
        });
    }

    private Object deserializePayload(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
