package com.recordyourwork.notification.controller;

import com.recordyourwork.notification.dto.NotificationDto;
import com.recordyourwork.notification.dto.NotificationSummaryResponse;
import com.recordyourwork.notification.service.NotificationService;
import com.recordyourwork.security.SecurityUtils;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<NotificationSummaryResponse> getNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(
                notificationService.getSummaryAndEvaluate(SecurityUtils.getCurrentUserId(), page, size));
    }

    @PostMapping("/evaluate")
    public ResponseEntity<List<NotificationDto>> evaluateHourly() {
        return ResponseEntity.ok(
                notificationService.evaluateHourlyRemindersForUser(SecurityUtils.getCurrentUserId()));
    }

    @PostMapping("/test")
    public ResponseEntity<NotificationDto> createTestNotification() {
        return ResponseEntity.ok(notificationService.createTestNotification(SecurityUtils.getCurrentUserId()));
    }

    @PatchMapping("/{id}/delivered")
    public ResponseEntity<NotificationDto> markDelivered(@PathVariable Long id) {
        return ResponseEntity.ok(
                notificationService.markStatus(SecurityUtils.getCurrentUserId(), id, "DELIVERED", null));
    }

    @PatchMapping("/{id}/open")
    public ResponseEntity<NotificationDto> markOpened(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body
    ) {
        String action = body != null ? body.get("actionTaken") : null;
        return ResponseEntity.ok(
                notificationService.markStatus(SecurityUtils.getCurrentUserId(), id, "OPENED", action));
    }

    @PatchMapping("/{id}/dismiss")
    public ResponseEntity<NotificationDto> dismiss(@PathVariable Long id) {
        return ResponseEntity.ok(
                notificationService.markStatus(SecurityUtils.getCurrentUserId(), id, "DISMISSED", "DISMISSED"));
    }
}
