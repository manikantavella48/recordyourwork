package com.recordyourwork.goals.service;

import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.goals.dto.GoalRequest;
import com.recordyourwork.goals.dto.GoalResponse;
import com.recordyourwork.goals.entity.Goal;
import com.recordyourwork.goals.repository.GoalRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoalService {

    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "COMPLETED", "PAUSED", "CANCELLED");
    private final GoalRepository goalRepository;

    public GoalService(GoalRepository goalRepository) {
        this.goalRepository = goalRepository;
    }

    @Transactional(readOnly = true)
    public List<GoalResponse> listGoals(Long userId) {
        return goalRepository.findByUserIdAndDeletedAtIsNullOrderByEndDateAsc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public GoalResponse createGoal(Long userId, GoalRequest request) {
        validateDates(request);
        Goal goal = new Goal();
        goal.setGoalUuid(UUID.randomUUID().toString());
        goal.setUserId(userId);
        applyFields(goal, request);
        return toResponse(goalRepository.saveAndFlush(goal));
    }

    @Transactional
    public GoalResponse updateGoal(Long userId, Long goalId, GoalRequest request) {
        validateDates(request);
        Goal goal = requireOwned(userId, goalId);
        applyFields(goal, request);
        return toResponse(goalRepository.saveAndFlush(goal));
    }

    @Transactional
    public GoalResponse updateProgress(Long userId, Long goalId, BigDecimal currentValue) {
        if (currentValue == null || currentValue.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Progress value cannot be negative");
        }
        Goal goal = requireOwned(userId, goalId);
        goal.setCurrentValue(currentValue);
        if (currentValue.compareTo(goal.getTargetValue()) >= 0) {
            goal.setStatus("COMPLETED");
        } else if ("COMPLETED".equals(goal.getStatus())) {
            goal.setStatus("ACTIVE");
        }
        return toResponse(goalRepository.saveAndFlush(goal));
    }

    @Transactional
    public void deleteGoal(Long userId, Long goalId) {
        Goal goal = requireOwned(userId, goalId);
        goal.setDeletedAt(Instant.now());
        goalRepository.saveAndFlush(goal);
    }

    private Goal requireOwned(Long userId, Long goalId) {
        Goal goal = goalRepository.findByGoalIdAndDeletedAtIsNull(goalId)
                .orElseThrow(() -> new ResourceNotFoundException("Goal not found"));
        if (!goal.getUserId().equals(userId)) {
            throw new ForbiddenException("Access denied for this goal");
        }
        return goal;
    }

    private void validateDates(GoalRequest req) {
        if (req.endDate().isBefore(req.startDate())) {
            throw new BadRequestException("End date must be on or after start date");
        }
    }

    private void applyFields(Goal goal, GoalRequest req) {
        goal.setTitle(req.title().trim());
        goal.setDescription(req.description() != null && !req.description().isBlank() ? req.description().trim() : null);
        goal.setTargetValue(req.targetValue());
        BigDecimal current = req.currentValue() != null ? req.currentValue() : BigDecimal.ZERO;
        goal.setCurrentValue(current);
        goal.setUnit(req.unit() != null && !req.unit().isBlank() ? req.unit().trim() : "hours");
        goal.setPeriod(req.period() != null && !req.period().isBlank()
                ? req.period().trim().toUpperCase(Locale.ROOT)
                : "MONTHLY");
        goal.setStartDate(req.startDate());
        goal.setEndDate(req.endDate());

        String status = req.status() != null && !req.status().isBlank()
                ? req.status().trim().toUpperCase(Locale.ROOT)
                : "ACTIVE";
        if (!VALID_STATUSES.contains(status)) {
            throw new BadRequestException("Unsupported goal status: " + status);
        }
        if (current.compareTo(req.targetValue()) >= 0) {
            status = "COMPLETED";
        }
        goal.setStatus(status);
    }

    private GoalResponse toResponse(Goal g) {
        double pct = g.getTargetValue().compareTo(BigDecimal.ZERO) > 0
                ? Math.min(100.0, g.getCurrentValue()
                        .multiply(BigDecimal.valueOf(100))
                        .divide(g.getTargetValue(), 2, RoundingMode.HALF_UP)
                        .doubleValue())
                : 0.0;
        return new GoalResponse(
                g.getGoalId(),
                g.getGoalUuid(),
                g.getTitle(),
                g.getDescription(),
                g.getTargetValue(),
                g.getCurrentValue(),
                pct,
                g.getUnit(),
                g.getPeriod(),
                g.getStartDate(),
                g.getEndDate(),
                g.getStatus(),
                g.getVersion(),
                g.getCreatedAt(),
                g.getUpdatedAt()
        );
    }
}
