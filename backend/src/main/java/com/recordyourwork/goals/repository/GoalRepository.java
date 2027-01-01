package com.recordyourwork.goals.repository;

import com.recordyourwork.goals.entity.Goal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoalRepository extends JpaRepository<Goal, Long> {
    List<Goal> findByUserIdAndDeletedAtIsNullOrderByEndDateAsc(Long userId);

    Optional<Goal> findByGoalIdAndDeletedAtIsNull(Long goalId);
}
