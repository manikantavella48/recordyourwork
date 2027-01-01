package com.recordyourwork.notification.service;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.notification.dto.NotificationDto;
import com.recordyourwork.notification.dto.NotificationSummaryResponse;
import com.recordyourwork.notification.entity.Notification;
import com.recordyourwork.notification.repository.NotificationRepository;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.entity.UserSettings;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.service.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final ActivityRepository activityRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final Clock clock;

    @Autowired
    public NotificationService(
            NotificationRepository notificationRepository,
            ActivityRepository activityRepository,
            UserRepository userRepository,
            UserService userService
    ) {
        this(notificationRepository, activityRepository, userRepository, userService, Clock.systemUTC());
    }

    public NotificationService(
            NotificationRepository notificationRepository,
            ActivityRepository activityRepository,
            UserRepository userRepository,
            UserService userService,
            Clock clock
    ) {
        this.notificationRepository = notificationRepository;
        this.activityRepository = activityRepository;
        this.userRepository = userRepository;
        this.userService = userService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void runHourlyReminderSweep() {
        for (User user : userRepository.findAll()) {
            if ("ACTIVE".equalsIgnoreCase(user.getStatus())) {
                evaluateHourlyRemindersForUser(user.getUserId());
            }
        }
    }

    /**
     * Evaluates the most recently completed hour boundary (and missed working hours today)
     * for the given user, creating idempotent reminder records without duplicates.
     */
    @Transactional
    public List<NotificationDto> evaluateHourlyRemindersForUser(Long userId) {
        UserSettings settings = userService.getOrCreateSettings(userId);
        if (!settings.isNotificationEnabled()) {
            return List.of();
        }

        ZoneId zone = ZoneId.of(settings.getTimezone());
        ZonedDateTime nowLocal = Instant.now(clock).atZone(zone);
        ZonedDateTime boundaryLocal = nowLocal.truncatedTo(ChronoUnit.HOURS);
        ZonedDateTime prevHourStart = boundaryLocal.minusHours(1);

        List<NotificationDto> created = new ArrayList<>();
        // Only evaluate same-day boundary and missed working-hour blocks up to current hour
        LocalDate today = nowLocal.toLocalDate();
        LocalTime workStart = settings.getWorkingStart();
        LocalTime workEnd = settings.getWorkingEnd();

        if (prevHourStart.toLocalDate().equals(today)) {
            LocalTime slotStart = prevHourStart.toLocalTime();
            LocalTime slotEnd = boundaryLocal.toLocalTime();
            boolean inWorkingHours = !slotStart.isBefore(workStart) && slotStart.isBefore(workEnd);
            List<Activity> activitiesInSlot = activityRepository.findOverlappingActivities(
                    userId, today, slotStart, slotEnd.equals(LocalTime.MIDNIGHT) ? LocalTime.of(23, 59, 59) : slotEnd, null);

            List<Activity> uncompleted = activitiesInSlot.stream()
                    .filter(a -> a.getStatus() == ActivityStatus.NOT_STARTED || a.getStatus() == ActivityStatus.IN_PROGRESS)
                    .toList();

            if (!uncompleted.isEmpty()) {
                Activity first = uncompleted.get(0);
                Notification createdNotif = createIfAbsent(
                        userId,
                        first.getActivityId(),
                        boundaryLocal.toInstant(),
                        "MISSED_HOUR",
                        "Review unfinished hour (" + slotStart + "–" + slotEnd + ")",
                        uncompleted.size() + " planned activity(s) such as '" + first.getTitle()
                                + "' still need a status update.",
                        prevHourStart.getHour()
                );
                if (createdNotif != null) {
                    created.add(toDto(createdNotif));
                }
            } else if (inWorkingHours) {
                Notification createdNotif = createIfAbsent(
                        userId,
                        activitiesInSlot.isEmpty() ? null : activitiesInSlot.get(0).getActivityId(),
                        boundaryLocal.toInstant(),
                        "HOURLY_REMINDER",
                        "Hourly check-in (" + slotStart + "–" + slotEnd + ")",
                        activitiesInSlot.isEmpty()
                                ? "No activity recorded for " + slotStart + "–" + slotEnd + ". Log your work or plan the next hour."
                                : "Completed hour review for " + slotStart + "–" + slotEnd + ".",
                        prevHourStart.getHour()
                );
                if (createdNotif != null) {
                    created.add(toDto(createdNotif));
                }
            }
        }
        return created;
    }

    @Transactional
    public NotificationDto createTestNotification(Long userId) {
        UserSettings settings = userService.getOrCreateSettings(userId);
        ZoneId zone = ZoneId.of(settings.getTimezone());
        ZonedDateTime now = Instant.now(clock).atZone(zone);

        Notification n = new Notification();
        n.setUserId(userId);
        n.setScheduledAt(now.toInstant());
        n.setNotificationType("CUSTOM_TEST");
        n.setTitle("Test Hourly Reminder");
        n.setMessage("Hourly notification engine is active for timezone " + settings.getTimezone() + ".");
        n.setScheduledHour(now.getHour());
        n.setDeliveryStatus("SCHEDULED");
        return toDto(notificationRepository.save(n));
    }

    @Transactional
    public NotificationSummaryResponse getSummaryAndEvaluate(Long userId, int page, int size) {
        evaluateHourlyRemindersForUser(userId);
        UserSettings settings = userService.getOrCreateSettings(userId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));

        var paged = notificationRepository.findByUserIdOrderByScheduledAtDesc(
                userId, PageRequest.of(safePage, safeSize)).map(this::toDto);
        List<NotificationDto> pending = notificationRepository
                .findByUserIdAndDeliveryStatusInOrderByScheduledAtDesc(userId, List.of("SCHEDULED", "DELIVERED"))
                .stream()
                .map(this::toDto)
                .toList();
        long unreadCount = notificationRepository.countByUserIdAndDeliveryStatusIn(
                userId, List.of("SCHEDULED", "DELIVERED"));

        return new NotificationSummaryResponse(
                settings.isNotificationEnabled(),
                settings.getTimezone(),
                unreadCount,
                pending,
                PagedResponse.from(paged)
        );
    }

    @Transactional
    public NotificationDto markStatus(Long userId, Long notificationId, String nextStatus, String actionTaken) {
        Notification n = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!n.getUserId().equals(userId)) {
            throw new ForbiddenException("Cannot update another user's notification");
        }
        Instant now = Instant.now(clock);
        n.setDeliveryStatus(nextStatus);
        if ("DELIVERED".equals(nextStatus) && n.getDeliveredAt() == null) {
            n.setDeliveredAt(now);
        }
        if ("OPENED".equals(nextStatus)) {
            if (n.getDeliveredAt() == null) {
                n.setDeliveredAt(now);
            }
            n.setOpenedAt(now);
        }
        if (actionTaken != null && !actionTaken.isBlank()) {
            n.setActionTaken(actionTaken.trim());
        }
        return toDto(notificationRepository.save(n));
    }

    private Notification createIfAbsent(
            Long userId,
            Long activityId,
            Instant scheduledAt,
            String type,
            String title,
            String message,
            int hour
    ) {
        if (notificationRepository.existsByUserIdAndNotificationTypeAndScheduledAt(userId, type, scheduledAt)) {
            return null;
        }
        Notification n = new Notification();
        n.setUserId(userId);
        n.setActivityId(activityId);
        n.setScheduledAt(scheduledAt);
        n.setNotificationType(type);
        n.setTitle(title);
        n.setMessage(message);
        n.setScheduledHour(hour);
        n.setDeliveryStatus("SCHEDULED");
        return notificationRepository.save(n);
    }

    private NotificationDto toDto(Notification n) {
        return new NotificationDto(
                n.getNotificationId(),
                n.getActivityId(),
                n.getNotificationType(),
                n.getTitle(),
                n.getMessage(),
                n.getScheduledHour(),
                n.getDeliveryStatus(),
                n.getActionTaken(),
                n.getScheduledAt(),
                n.getDeliveredAt(),
                n.getOpenedAt(),
                n.getCreatedAt()
        );
    }
}
