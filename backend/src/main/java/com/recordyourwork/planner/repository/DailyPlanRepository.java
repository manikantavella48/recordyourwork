package com.recordyourwork.planner.repository;

import com.recordyourwork.planner.entity.DailyPlan;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyPlanRepository extends JpaRepository<DailyPlan, Long> {

    Optional<DailyPlan> findByUserIdAndPlanDate(Long userId, LocalDate planDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT dp FROM DailyPlan dp WHERE dp.userId = :userId AND dp.planDate = :planDate")
    Optional<DailyPlan> findByUserIdAndPlanDateForUpdate(
            @Param("userId") Long userId,
            @Param("planDate") LocalDate planDate
    );
}
