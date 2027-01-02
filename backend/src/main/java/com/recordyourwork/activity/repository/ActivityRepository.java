package com.recordyourwork.activity.repository;

import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.activity.entity.ActivityStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActivityRepository extends JpaRepository<Activity, Long> {

    Optional<Activity> findByActivityIdAndDeletedAtIsNull(Long activityId);

    Optional<Activity> findByActivityUuidAndUserId(String activityUuid, Long userId);

    @Query("""
            SELECT a FROM Activity a
            WHERE a.userId = :userId
              AND a.activityDate = :date
              AND a.deletedAt IS NULL
            ORDER BY a.startTime ASC, a.endTime ASC
            """)
    List<Activity> findActiveByUserAndDate(@Param("userId") Long userId, @Param("date") LocalDate date);

    @Query("""
            SELECT a FROM Activity a
            WHERE a.userId = :userId
              AND a.activityDate = :date
              AND a.deletedAt IS NULL
              AND (:excludeId IS NULL OR a.activityId <> :excludeId)
              AND a.startTime < :endTime
              AND a.endTime > :startTime
            """)
    List<Activity> findOverlappingActivities(
            @Param("userId") Long userId,
            @Param("date") LocalDate date,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime,
            @Param("excludeId") Long excludeId
    );

    @Query("""
            SELECT a FROM Activity a
            WHERE a.userId = :userId
              AND a.activityDate BETWEEN :fromDate AND :toDate
              AND a.deletedAt IS NULL
            ORDER BY a.activityDate ASC, a.startTime ASC
            """)
    List<Activity> findActiveByUserAndDateBetween(
            @Param("userId") Long userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );

    @Query("""
            SELECT a FROM Activity a
            WHERE a.userId = :userId
              AND a.deletedAt IS NULL
              AND (:fromDate IS NULL OR a.activityDate >= :fromDate)
              AND (:toDate IS NULL OR a.activityDate <= :toDate)
              AND (:status IS NULL OR a.status = :status)
              AND (
                :query IS NULL
                OR LOWER(a.title) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(COALESCE(a.description, '')) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(COALESCE(a.remarks, '')) LIKE LOWER(CONCAT('%', :query, '%'))
              )
            ORDER BY a.activityDate DESC, a.startTime ASC
            """)
    Page<Activity> searchUserActivities(
            @Param("userId") Long userId,
            @Param("query") String query,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("status") ActivityStatus status,
            Pageable pageable
    );

    @Query("""
            SELECT a FROM Activity a
            WHERE a.userId = :userId
              AND (:since IS NULL OR a.updatedAt >= :since)
            ORDER BY a.updatedAt ASC
            """)
    List<Activity> findChangedSince(@Param("userId") Long userId, @Param("since") Instant since);

    @Query("""
            SELECT a FROM Activity a
            WHERE a.deletedAt IS NULL
              AND a.activityDate BETWEEN :fromDate AND :toDate
            ORDER BY a.userId ASC, a.activityDate ASC, a.startTime ASC
            """)
    List<Activity> findAllActiveBetween(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );

    @Query("""
            SELECT a FROM Activity a
            WHERE a.deletedAt IS NULL
              AND a.userId IN :userIds
              AND a.activityDate BETWEEN :fromDate AND :toDate
            ORDER BY a.userId ASC, a.activityDate ASC, a.startTime ASC
            """)
    List<Activity> findActiveByUsersAndDateBetween(
            @Param("userIds") List<Long> userIds,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );

    long countByDepartmentIdAndDeletedAtIsNull(Long departmentId);

    long countByDepartmentId(Long departmentId);

    long countByDeletedAtIsNull();
}
