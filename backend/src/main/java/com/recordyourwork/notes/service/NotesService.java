package com.recordyourwork.notes.service;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.activity.service.ActivityService;
import com.recordyourwork.common.ConflictException;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.notes.dto.NoteOverviewDto;
import com.recordyourwork.notes.dto.NoteRequest;
import com.recordyourwork.notes.dto.NoteResponse;
import com.recordyourwork.notes.entity.Note;
import com.recordyourwork.notes.repository.NoteRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotesService {

    private final NoteRepository noteRepository;
    private final ActivityRepository activityRepository;
    private final ActivityService activityService;

    public NotesService(
            NoteRepository noteRepository,
            ActivityRepository activityRepository,
            ActivityService activityService
    ) {
        this.noteRepository = noteRepository;
        this.activityRepository = activityRepository;
        this.activityService = activityService;
    }

    @Transactional
    public NoteResponse addNote(Long userId, Long activityId, NoteRequest request) {
        Activity activity = activityService.requireOwnedActivity(userId, activityId);
        if (!activity.getUserId().equals(userId)) {
            throw new ForbiddenException("Cannot add notes to another user's activity");
        }

        if (request.noteUuid() != null && !request.noteUuid().isBlank()) {
            Optional<Note> existing = noteRepository.findByNoteUuidAndUserId(request.noteUuid().trim(), userId);
            if (existing.isPresent() && existing.get().getDeletedAt() == null) {
                return toResponse(existing.get());
            }
        }

        Note note = new Note();
        note.setNoteUuid(
                request.noteUuid() != null && !request.noteUuid().isBlank()
                        ? request.noteUuid().trim()
                        : UUID.randomUUID().toString()
        );
        note.setUserId(activity.getUserId());
        note.setActivityId(activity.getActivityId());
        note.setNoteTitle(trimToNull(request.noteTitle()));
        note.setNoteContent(request.noteContent().trim());
        note = noteRepository.saveAndFlush(note);
        return toResponse(note);
    }

    @Transactional(readOnly = true)
    public List<NoteResponse> listNotes(Long userId, Long activityId) {
        Activity activity = activityService.requireOwnedActivity(userId, activityId);
        return noteRepository.findByActivityIdAndUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                        activity.getActivityId(), userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<NoteOverviewDto> searchAllNotes(Long userId, String query, int page, int size) {
        String normalized = (query == null || query.isBlank()) ? null : query.trim();
        Page<Note> notesPage = noteRepository.searchUserNotes(
                userId, normalized, PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size))));

        Page<NoteOverviewDto> mapped = notesPage.map(n -> {
            Activity act = activityRepository.findByActivityIdAndDeletedAtIsNull(n.getActivityId()).orElse(null);
            return new NoteOverviewDto(
                    n.getNoteId(),
                    n.getNoteUuid(),
                    n.getActivityId(),
                    act != null ? act.getTitle() : "Activity #" + n.getActivityId(),
                    act != null ? act.getActivityDate() : null,
                    n.getNoteTitle(),
                    n.getNoteContent(),
                    n.getVersion(),
                    n.getCreatedAt(),
                    n.getUpdatedAt()
            );
        });
        return PagedResponse.from(mapped);
    }

    @Transactional
    public NoteResponse updateNote(Long userId, Long noteId, NoteRequest request) {
        Note note = requireOwnedNote(userId, noteId);
        if (request.version() != null && !request.version().equals(note.getVersion())) {
            throw new ConflictException(
                    "Note version conflict",
                    Map.of(
                            "conflictType", "VERSION_MISMATCH",
                            "serverVersion", note.getVersion(),
                            "serverRecord", toResponse(note)
                    )
            );
        }

        note.setNoteTitle(trimToNull(request.noteTitle()));
        note.setNoteContent(request.noteContent().trim());
        note = noteRepository.saveAndFlush(note);
        return toResponse(note);
    }

    @Transactional
    public void deleteNote(Long userId, Long noteId) {
        Note note = requireOwnedNote(userId, noteId);
        note.setDeletedAt(Instant.now());
        noteRepository.saveAndFlush(note);
    }

    public Note requireOwnedNote(Long userId, Long noteId) {
        Note note = noteRepository.findByNoteIdAndDeletedAtIsNull(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
        if (!note.getUserId().equals(userId)) {
            throw new ForbiddenException("You do not have permission to access this note");
        }
        // Inherit and verify owning activity ownership as well
        activityService.requireOwnedActivity(userId, note.getActivityId());
        return note;
    }

    public NoteResponse toResponse(Note note) {
        return new NoteResponse(
                note.getNoteId(),
                note.getNoteUuid(),
                note.getActivityId(),
                note.getUserId(),
                note.getNoteTitle(),
                note.getNoteContent(),
                note.getVersion(),
                note.getCreatedAt(),
                note.getUpdatedAt(),
                note.getDeletedAt()
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
