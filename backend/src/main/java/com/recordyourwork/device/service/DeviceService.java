package com.recordyourwork.device.service;

import com.recordyourwork.common.BadRequestException;
import com.recordyourwork.common.ForbiddenException;
import com.recordyourwork.common.ResourceNotFoundException;
import com.recordyourwork.device.dto.DeviceResponse;
import com.recordyourwork.device.dto.RegisterDeviceRequest;
import com.recordyourwork.device.entity.Device;
import com.recordyourwork.device.repository.DeviceRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeviceService {

    private static final Set<String> PLATFORMS = Set.of("WEB", "ANDROID", "WINDOWS");
    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    @Transactional
    public DeviceResponse registerOrHeartbeat(Long userId, RegisterDeviceRequest request) {
        String platform = request.platform().trim().toUpperCase(Locale.ROOT);
        if (!PLATFORMS.contains(platform)) {
            throw new BadRequestException("Unsupported platform: " + request.platform());
        }
        String identifier = request.deviceIdentifier().trim();
        Device device = deviceRepository.findByUserIdAndDeviceIdentifier(userId, identifier)
                .orElseGet(() -> {
                    Device created = new Device();
                    created.setUserId(userId);
                    created.setDeviceIdentifier(identifier);
                    return created;
                });
        device.setPlatform(platform);
        if (request.pushToken() != null && !request.pushToken().isBlank()) {
            device.setPushToken(request.pushToken().trim());
        }
        device.setLastSeenAt(Instant.now());
        device = deviceRepository.save(device);
        return toResponse(device);
    }

    @Transactional(readOnly = true)
    public List<DeviceResponse> listUserDevices(Long userId) {
        return deviceRepository.findByUserIdOrderByLastSeenAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void removeDevice(Long userId, Long deviceId) {
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found"));
        if (!device.getUserId().equals(userId)) {
            throw new ForbiddenException("Cannot remove another user's device");
        }
        deviceRepository.delete(device);
    }

    private DeviceResponse toResponse(Device d) {
        return new DeviceResponse(
                d.getDeviceId(),
                d.getPlatform(),
                d.getDeviceIdentifier(),
                d.getPushToken() != null && !d.getPushToken().isBlank(),
                d.getLastSeenAt(),
                d.getCreatedAt()
        );
    }
}
