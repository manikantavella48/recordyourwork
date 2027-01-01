package com.recordyourwork.admin.service;

import com.recordyourwork.activity.repository.ActivityRepository;
import com.recordyourwork.admin.dto.AdminOverviewResponse;
import com.recordyourwork.admin.dto.AdminUserDto;
import com.recordyourwork.auth.entity.AuditLog;
import com.recordyourwork.auth.repository.AuditLogRepository;
import com.recordyourwork.auth.repository.RefreshTokenRepository;
import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.PagedResponse;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.notification.repository.NotificationRepository;
import com.recordyourwork.sync.repository.SyncLogRepository;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

    private static final Set<String> USER_STATUSES = Set.of("ACTIVE", "SUSPENDED", "DEACTIVATED");

    private final UserRepository userRepository;
    private final ActivityRepository activityRepository;
    private final NotificationRepository notificationRepository;
    private final SyncLogRepository syncLogRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;

    public AdminService(
            UserRepository userRepository,
            ActivityRepository activityRepository,
            NotificationRepository notificationRepository,
            SyncLogRepository syncLogRepository,
            RefreshTokenRepository refreshTokenRepository,
            AuditLogRepository auditLogRepository
    ) {
        this.userRepository = userRepository;
        this.activityRepository = activityRepository;
        this.notificationRepository = notificationRepository;
        this.syncLogRepository = syncLogRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview() {
        List<User> users = userRepository.findAll();
        long active = users.stream().filter(u -> "ACTIVE".equalsIgnoreCase(u.getStatus())).count();
        return new AdminOverviewResponse(
                users.size(),
                active,
                activityRepository.count(),
                notificationRepository.count(),
                syncLogRepository.count(),
                Instant.now()
        );
    }

    @Transactional(readOnly = true)
    public List<AdminUserDto> listUsers() {
        return userRepository.findAll(Sort.by(Sort.Direction.ASC, "userId")).stream()
                .map(u -> new AdminUserDto(
                        u.getUserId(),
                        u.getFullName(),
                        u.getEmail(),
                        u.getRole(),
                        u.getStatus(),
                        u.isEmailVerified(),
                        u.getCreatedAt()
                ))
                .toList();
    }

    @Transactional
    public AdminUserDto updateUserStatus(Long actorAdminId, Long targetUserId, String status) {
        if (actorAdminId.equals(targetUserId)) {
            throw new BadRequestException("Administrators cannot deactivate their own active session");
        }
        String normalized = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!USER_STATUSES.contains(normalized)) {
            throw new BadRequestException("Unsupported account status: " + status);
        }
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setStatus(normalized);
        userRepository.save(user);

        if (!"ACTIVE".equals(normalized)) {
            refreshTokenRepository.revokeAllForUser(targetUserId, Instant.now());
        }

        AuditLog log = new AuditLog();
        log.setActorUserId(actorAdminId);
        log.setEventType("ADMIN_USER_STATUS_CHANGED");
        log.setTargetType("USER");
        log.setTargetId(String.valueOf(targetUserId));
        log.setDetails("Account status set to " + normalized);
        auditLogRepository.save(log);

        return new AdminUserDto(
                user.getUserId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.getStatus(),
                user.isEmailVerified(),
                user.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLog> getAuditLogs(int page, int size) {
        var result = auditLogRepository.findAll(
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)),
                        Sort.by(Sort.Direction.DESC, "createdAt")));
        return PagedResponse.from(result);
    }
}
