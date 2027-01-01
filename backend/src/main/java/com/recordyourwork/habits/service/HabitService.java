package com.recordyourwork.habits.service;

import com.recordyourwork.calendar.service.CalendarService;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.habits.dto.HabitLogRequest;
import com.recordyourwork.habits.dto.HabitRequest;
import com.recordyourwork.habits.dto.HabitResponse;
import com.recordyourwork.habits.dto.HabitResponse.HabitLogDto;
import com.recordyourwork.habits.entity.Habit;
import com.recordyourwork.habits.entity.HabitLog;
import com.recordyourwork.habits.repository.HabitLogRepository;
import com.recordyourwork.habits.repository.HabitRepository;
import com.recordyourwork.user.service.UserService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HabitService {

    private static final Set<String> RULES = Set.of("DAILY", "WEEKDAYS", "WEEKLY");
    private static final Set<String> LOG_STATUSES = Set.of("DONE", "SKIPPED", "MISSED");

    private final HabitRepository habitRepository;
    private final HabitLogRepository habitLogRepository;
    private final CalendarService calendarService;
    private final UserService userService;

    public HabitService(
            HabitRepository habitRepository,
            HabitLogRepository habitLogRepository,
            CalendarService calendarService,
            UserService userService
    ) {
        this.habitRepository = habitRepository;
        this.habitLogRepository = habitLogRepository;
        this.calendarService = calendarService;
        this.userService = userService;
    }

    @Transactional(readOnly = true)
    public List<HabitResponse> listHabits(Long userId) {
        ZoneId zone = userService.getUserZoneId(userId);
        LocalDate today = calendarService.todayInZone(zone);
        return habitRepository.findByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(userId).stream()
                .map(h -> toResponse(h, today))
                .toList();
    }

    @Transactional
    public HabitResponse createHabit(Long userId, HabitRequest request) {
        Habit h = new Habit();
        h.setHabitUuid(UUID.randomUUID().toString());
        h.setUserId(userId);
        applyFields(h, request);
        h = habitRepository.saveAndFlush(h);
        LocalDate today = calendarService.todayInZone(userService.getUserZoneId(userId));
        return toResponse(h, today);
    }

    @Transactional
    public HabitResponse updateHabit(Long userId, Long habitId, HabitRequest request) {
        Habit h = requireOwned(userId, habitId);
        applyFields(h, request);
        h = habitRepository.saveAndFlush(h);
        LocalDate today = calendarService.todayInZone(userService.getUserZoneId(userId));
        return toResponse(h, today);
    }

    @Transactional
    public HabitResponse logHabit(Long userId, Long habitId, HabitLogRequest request) {
        Habit h = requireOwned(userId, habitId);
        ZoneId zone = userService.getUserZoneId(userId);
        LocalDate today = calendarService.todayInZone(zone);
        LocalDate logDate = request.logDate() != null ? request.logDate() : today;

        String status = request.status() != null && !request.status().isBlank()
                ? request.status().trim().toUpperCase(Locale.ROOT)
                : "DONE";
        if (!LOG_STATUSES.contains(status)) {
            throw new BadRequestException("Unsupported habit log status: " + status);
        }

        HabitLog log = habitLogRepository.findByHabitIdAndLogDate(h.getHabitId(), logDate)
                .orElseGet(() -> {
                    HabitLog created = new HabitLog();
                    created.setHabitId(h.getHabitId());
                    created.setUserId(userId);
                    created.setLogDate(logDate);
                    return created;
                });
        log.setStatus(status);
        log.setNote(request.note() != null && !request.note().isBlank() ? request.note().trim() : null);
        habitLogRepository.saveAndFlush(log);
        return toResponse(h, today);
    }

    @Transactional(readOnly = true)
    public List<HabitLogDto> getLogs(Long userId, Long habitId) {
        Habit h = requireOwned(userId, habitId);
        return habitLogRepository.findByHabitIdAndUserIdOrderByLogDateDesc(h.getHabitId(), userId).stream()
                .map(l -> new HabitLogDto(l.getHabitLogId(), l.getLogDate(), l.getStatus(), l.getNote()))
                .toList();
    }

    @Transactional
    public void deleteHabit(Long userId, Long habitId) {
        Habit h = requireOwned(userId, habitId);
        h.setDeletedAt(Instant.now());
        habitRepository.saveAndFlush(h);
    }

    private Habit requireOwned(Long userId, Long habitId) {
        Habit h = habitRepository.findByHabitIdAndDeletedAtIsNull(habitId)
                .orElseThrow(() -> new ResourceNotFoundException("Habit not found"));
        if (!h.getUserId().equals(userId)) {
            throw new ForbiddenException("Access denied for this habit");
        }
        return h;
    }

    private void applyFields(Habit h, HabitRequest req) {
        h.setTitle(req.title().trim());
        h.setDescription(req.description() != null && !req.description().isBlank() ? req.description().trim() : null);
        String rule = req.recurrenceRule() != null && !req.recurrenceRule().isBlank()
                ? req.recurrenceRule().trim().toUpperCase(Locale.ROOT)
                : "DAILY";
        if (!RULES.contains(rule)) {
            throw new BadRequestException("Unsupported recurrence rule: " + rule);
        }
        h.setRecurrenceRule(rule);
        h.setTargetCount(req.targetCount() != null ? req.targetCount() : 1);
        if (req.active() != null) {
            h.setActive(req.active());
        }
    }

    private HabitResponse toResponse(Habit h, LocalDate today) {
        List<HabitLog> logs = habitLogRepository.findByHabitIdAndUserIdOrderByLogDateDesc(
                h.getHabitId(), h.getUserId());
        Set<LocalDate> doneDates = logs.stream()
                .filter(l -> "DONE".equalsIgnoreCase(l.getStatus()))
                .map(HabitLog::getLogDate)
                .collect(Collectors.toSet());

        boolean doneToday = doneDates.contains(today);
        int streak = 0;
        LocalDate cursor = doneToday ? today : today.minusDays(1);
        while (doneDates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }

        List<HabitLogDto> recent = logs.stream()
                .limit(14)
                .map(l -> new HabitLogDto(l.getHabitLogId(), l.getLogDate(), l.getStatus(), l.getNote()))
                .toList();

        return new HabitResponse(
                h.getHabitId(),
                h.getHabitUuid(),
                h.getTitle(),
                h.getDescription(),
                h.getRecurrenceRule(),
                h.getTargetCount(),
                h.isActive(),
                streak,
                doneDates.size(),
                doneToday,
                recent,
                h.getCreatedAt()
        );
    }
}
