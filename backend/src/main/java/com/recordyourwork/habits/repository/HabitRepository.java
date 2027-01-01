package com.recordyourwork.habits.repository;

import com.recordyourwork.habits.entity.Habit;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HabitRepository extends JpaRepository<Habit, Long> {
    List<Habit> findByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(Long userId);

    Optional<Habit> findByHabitIdAndDeletedAtIsNull(Long habitId);
}
