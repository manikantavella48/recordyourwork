package com.recordyourwork.device.repository;

import com.recordyourwork.device.entity.Device;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceRepository extends JpaRepository<Device, Long> {
    List<Device> findByUserIdOrderByLastSeenAtDesc(Long userId);

    Optional<Device> findByUserIdAndDeviceIdentifier(Long userId, String deviceIdentifier);
}
