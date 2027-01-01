package com.recordyourwork.habits.controller;

import com.recordyourwork.habits.dto.HabitLogRequest;
import com.recordyourwork.habits.dto.HabitRequest;
import com.recordyourwork.habits.dto.HabitResponse;
import com.recordyourwork.habits.dto.HabitResponse.HabitLogDto;
import com.recordyourwork.habits.service.HabitService;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/habits")
public class HabitController {

    private final HabitService habitService;

    public HabitController(HabitService habitService) {
        this.habitService = habitService;
    }

    @GetMapping
    public ResponseEntity<List<HabitResponse>> listHabits() {
        return ResponseEntity.ok(habitService.listHabits(SecurityUtils.getCurrentUserId()));
    }

    @PostMapping
    public ResponseEntity<HabitResponse> createHabit(@Valid @RequestBody HabitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(habitService.createHabit(SecurityUtils.getCurrentUserId(), request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<HabitResponse> updateHabit(@PathVariable Long id, @Valid @RequestBody HabitRequest request) {
        return ResponseEntity.ok(habitService.updateHabit(SecurityUtils.getCurrentUserId(), id, request));
    }

    @PostMapping("/{id}/logs")
    public ResponseEntity<HabitResponse> logHabit(
            @PathVariable Long id,
            @RequestBody(required = false) HabitLogRequest request
    ) {
        HabitLogRequest effective = request != null ? request : new HabitLogRequest(null, "DONE", null);
        return ResponseEntity.ok(habitService.logHabit(SecurityUtils.getCurrentUserId(), id, effective));
    }

    @GetMapping("/{id}/logs")
    public ResponseEntity<List<HabitLogDto>> getLogs(@PathVariable Long id) {
        return ResponseEntity.ok(habitService.getLogs(SecurityUtils.getCurrentUserId(), id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteHabit(@PathVariable Long id) {
        habitService.deleteHabit(SecurityUtils.getCurrentUserId(), id);
        return ResponseEntity.noContent().build();
    }
}
