package com.recordyourwork.user.service;

import com.recordyourwork.activity.mapper.ActivityMapper;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.goals.service.GoalService;
import com.recordyourwork.habits.service.HabitService;
import com.recordyourwork.notes.repository.NoteRepository;
import com.recordyourwork.notes.service.NotesService;
import com.recordyourwork.notification.repository.NotificationRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserBackupService {

    private final UserService userService;
    private final ActivityRepository activityRepository;
    private final ActivityMapper activityMapper;
    private final NoteRepository noteRepository;
    private final NotesService notesService;
    private final GoalService goalService;
    private final HabitService habitService;
    private final NotificationRepository notificationRepository;

    public UserBackupService(
            UserService userService,
            ActivityRepository activityRepository,
            ActivityMapper activityMapper,
            NoteRepository noteRepository,
            NotesService notesService,
            GoalService goalService,
            HabitService habitService,
            NotificationRepository notificationRepository
    ) {
        this.userService = userService;
        this.activityRepository = activityRepository;
        this.activityMapper = activityMapper;
        this.noteRepository = noteRepository;
        this.notesService = notesService;
        this.goalService = goalService;
        this.habitService = habitService;
        this.notificationRepository = notificationRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> exportUserBackup(Long userId) {
        var categories = activityMapper.preloadCategories(userId);
        var activities = activityRepository.findChangedSince(userId, null).stream()
                .filter(a -> a.getDeletedAt() == null)
                .map(a -> activityMapper.toResponse(a, categories))
                .toList();
        var notes = noteRepository.findChangedSince(userId, null).stream()
                .filter(n -> n.getDeletedAt() == null)
                .map(notesService::toResponse)
                .toList();
        var notifications = notificationRepository.findByUserIdOrderByScheduledAtDesc(
                userId, PageRequest.of(0, 200)).getContent();

        Map<String, Object> backup = new LinkedHashMap<>();
        backup.put("exportedAt", Instant.now());
        backup.put("profile", userService.getProfile(userId));
        backup.put("activities", activities);
        backup.put("notes", notes);
        backup.put("goals", goalService.listGoals(userId));
        backup.put("habits", habitService.listHabits(userId));
        backup.put("notifications", notifications);
        return backup;
    }
}
