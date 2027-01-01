package com.recordyourwork.planner.controller;

import com.recordyourwork.planner.dto.CopyPlanRequest;
import com.recordyourwork.planner.dto.CopyPlanResponse;
import com.recordyourwork.planner.dto.DailyPlanResponse;
import com.recordyourwork.planner.dto.UpdateDailyPlanRequest;
import com.recordyourwork.planner.service.PlannerService;
import com.recordyourwork.security.SecurityUtils;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/plans")
public class PlannerController {

    private final PlannerService plannerService;

    public PlannerController(PlannerService plannerService) {
        this.plannerService = plannerService;
    }

    @GetMapping("/today")
    public ResponseEntity<DailyPlanResponse> getTodayPlan() {
        return ResponseEntity.ok(plannerService.getTodayPlan(SecurityUtils.getCurrentUserId()));
    }

    @GetMapping("/{date}")
    public ResponseEntity<DailyPlanResponse> getPlanForDate(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(plannerService.getPlanForDate(SecurityUtils.getCurrentUserId(), date));
    }

    @PutMapping("/{date}")
    public ResponseEntity<DailyPlanResponse> updatePlanNotes(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestBody UpdateDailyPlanRequest request
    ) {
        return ResponseEntity.ok(
                plannerService.updatePlanNotes(SecurityUtils.getCurrentUserId(), date, request));
    }

    @PostMapping("/{date}/copy")
    public ResponseEntity<CopyPlanResponse> copyPlan(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody CopyPlanRequest request
    ) {
        return ResponseEntity.ok(plannerService.copyPlan(
                SecurityUtils.getCurrentUserId(), date, request.targetDate()));
    }
}
