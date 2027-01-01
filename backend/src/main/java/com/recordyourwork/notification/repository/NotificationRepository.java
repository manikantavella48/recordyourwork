package com.recordyourwork.notification.repository;

import com.recordyourwork.notification.entity.Notification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    boolean existsByUserIdAndNotificationTypeAndScheduledAt(
            Long userId, String notificationType, Instant scheduledAt);

    Page<Notification> findByUserIdOrderByScheduledAtDesc(Long userId, Pageable pageable);

    List<Notification> findByUserIdAndDeliveryStatusInOrderByScheduledAtDesc(
            Long userId, List<String> statuses);

    long countByUserIdAndDeliveryStatusIn(Long userId, List<String> statuses);
}
