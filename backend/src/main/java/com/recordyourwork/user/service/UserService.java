package com.recordyourwork.user.service;

import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.department.entity.Department;
import com.recordyourwork.department.repository.DepartmentRepository;
import com.recordyourwork.rbac.model.RoleType;
import com.recordyourwork.rbac.service.RbacService;
import com.recordyourwork.user.dto.UpdateProfileRequest;
import com.recordyourwork.user.dto.UserProfileResponse;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.entity.UserSettings;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.repository.UserSettingsRepository;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final Set<String> VALID_THEMES = Set.of("LIGHT", "DARK", "SYSTEM");

    private final UserRepository userRepository;
    private final UserSettingsRepository settingsRepository;
    private final DepartmentRepository departmentRepository;
    private final RbacService rbacService;
    private final String defaultTimezone;

    public UserService(
            UserRepository userRepository,
            UserSettingsRepository settingsRepository,
            DepartmentRepository departmentRepository,
            RbacService rbacService,
            @Value("${app.defaults.timezone:Asia/Kolkata}") String defaultTimezone
    ) {
        this.userRepository = userRepository;
        this.settingsRepository = settingsRepository;
        this.departmentRepository = departmentRepository;
        this.rbacService = rbacService;
        this.defaultTimezone = defaultTimezone;
    }

    @Transactional
    public UserProfileResponse getProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        UserSettings settings = getOrCreateSettings(userId);
        return toResponse(user, settings);
    }

    @Transactional
    public UserProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        UserSettings settings = getOrCreateSettings(userId);
        boolean userChanged = false;

        if (request.fullName() != null) {
            String trimmed = request.fullName().trim();
            if (trimmed.isEmpty() || trimmed.length() > 120) {
                throw new BadRequestException("Full name must be between 1 and 120 characters");
            }
            user.setFullName(trimmed);
            userChanged = true;
        }

        if (request.mobileNumber() != null) {
            String mobile = request.mobileNumber().trim();
            user.setMobileNumber(mobile.isEmpty() ? null : mobile);
            userChanged = true;
        }

        if (userChanged) {
            userRepository.save(user);
        }

        if (request.timezone() != null) {
            String tz = request.timezone().trim();
            validateTimezone(tz);
            settings.setTimezone(tz);
        }

        if (request.notificationEnabled() != null) {
            settings.setNotificationEnabled(request.notificationEnabled());
        }

        LocalTime nextStart = request.workingStart() != null ? request.workingStart() : settings.getWorkingStart();
        LocalTime nextEnd = request.workingEnd() != null ? request.workingEnd() : settings.getWorkingEnd();
        if (!nextEnd.isAfter(nextStart)) {
            throw new BadRequestException("Working end time must be after working start time");
        }
        settings.setWorkingStart(nextStart);
        settings.setWorkingEnd(nextEnd);

        if (request.theme() != null) {
            String normalizedTheme = request.theme().trim().toUpperCase();
            if (!VALID_THEMES.contains(normalizedTheme)) {
                throw new BadRequestException("Unsupported theme: " + request.theme());
            }
            settings.setTheme(normalizedTheme);
        }

        if (request.language() != null && !request.language().isBlank()) {
            settings.setLanguage(request.language().trim().toLowerCase());
        }

        settingsRepository.save(settings);
        return toResponse(user, settings);
    }

    @Transactional
    public UserSettings getOrCreateSettings(Long userId) {
        return settingsRepository.findByUserId(userId)
                .orElseGet(() -> {
                    UserSettings created = new UserSettings();
                    created.setUserId(userId);
                    created.setTimezone(defaultTimezone);
                    return settingsRepository.save(created);
                });
    }

    public ZoneId getUserZoneId(Long userId) {
        UserSettings settings = getOrCreateSettings(userId);
        return ZoneId.of(settings.getTimezone());
    }

    private void validateTimezone(String tz) {
        if (!ZoneId.getAvailableZoneIds().contains(tz)) {
            throw new BadRequestException("Invalid IANA timezone identifier: " + tz);
        }
    }

    public UserProfileResponse toResponse(User user, UserSettings settings) {
        String normalizedRole = RoleType.normalizeName(user.getRole());
        Long effectiveDeptId = user.getDepartmentId();
        if (effectiveDeptId == null && RoleType.HOD.name().equals(normalizedRole)) {
            effectiveDeptId = departmentRepository.findByHodUserIdAndDeletedAtIsNull(user.getUserId())
                    .map(Department::getDepartmentId)
                    .orElse(null);
        }
        Department dept = effectiveDeptId != null
                ? departmentRepository.findById(effectiveDeptId).orElse(null)
                : null;

        return new UserProfileResponse(
                user.getUserId(),
                user.getFullName(),
                user.getEmail(),
                normalizedRole,
                user.getStatus(),
                user.isEmailVerified(),
                user.getCreatedAt(),
                settings.getTimezone(),
                settings.isNotificationEnabled(),
                settings.getWorkingStart(),
                settings.getWorkingEnd(),
                settings.getTheme(),
                settings.getLanguage(),
                user.getEmployeeId(),
                user.getMobileNumber(),
                effectiveDeptId,
                dept != null ? dept.getDepartmentCode() : null,
                dept != null ? dept.getDepartmentName() : null,
                user.getDesignation(),
                user.getDateOfJoining(),
                rbacService.getPermissionNamesForRole(normalizedRole)
        );
    }
}
