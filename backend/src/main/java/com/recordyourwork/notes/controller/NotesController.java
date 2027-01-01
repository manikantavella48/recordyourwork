package com.recordyourwork.notes.controller;

import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.notes.dto.NoteOverviewDto;
import com.recordyourwork.notes.dto.NoteRequest;
import com.recordyourwork.notes.dto.NoteResponse;
import com.recordyourwork.notes.service.NotesService;
import com.recordyourwork.security.SecurityUtils;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class NotesController {

    private final NotesService notesService;

    public NotesController(NotesService notesService) {
        this.notesService = notesService;
    }

    @GetMapping("/notes")
    public ResponseEntity<PagedResponse<NoteOverviewDto>> searchAllNotes(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(
                notesService.searchAllNotes(SecurityUtils.getCurrentUserId(), query, page, size));
    }

    @PostMapping("/activities/{id}/notes")
    public ResponseEntity<NoteResponse> addNote(
            @PathVariable("id") Long activityId,
            @Valid @RequestBody NoteRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(notesService.addNote(SecurityUtils.getCurrentUserId(), activityId, request));
    }

    @GetMapping("/activities/{id}/notes")
    public ResponseEntity<List<NoteResponse>> listNotes(@PathVariable("id") Long activityId) {
        return ResponseEntity.ok(notesService.listNotes(SecurityUtils.getCurrentUserId(), activityId));
    }

    @PutMapping("/notes/{id}")
    public ResponseEntity<NoteResponse> updateNote(
            @PathVariable("id") Long noteId,
            @Valid @RequestBody NoteRequest request
    ) {
        return ResponseEntity.ok(notesService.updateNote(SecurityUtils.getCurrentUserId(), noteId, request));
    }

    @DeleteMapping("/notes/{id}")
    public ResponseEntity<Void> deleteNote(@PathVariable("id") Long noteId) {
        notesService.deleteNote(SecurityUtils.getCurrentUserId(), noteId);
        return ResponseEntity.noContent().build();
    }
}
