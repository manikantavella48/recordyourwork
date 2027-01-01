package com.recordyourwork.planner.service;

import com.recordyourwork.planner.entity.DailyPlan;
import com.recordyourwork.planner.repository.DailyPlanRepository;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlanAnchorService {

    private final DailyPlanRepository dailyPlanRepository;

    public PlanAnchorService(DailyPlanRepository dailyPlanRepository) {
        this.dailyPlanRepository = dailyPlanRepository;
    }

    @Transactional
    public DailyPlan getOrCreateAndLockPlan(Long userId, LocalDate date) {
        String lockKey = ("RYW_PLAN_" + userId + "_" + date).intern();
        synchronized (lockKey) {
            return dailyPlanRepository.findByUserIdAndPlanDateForUpdate(userId, date)
                    .orElseGet(() -> {
                        DailyPlan created = new DailyPlan();
                        created.setUserId(userId);
                        created.setPlanDate(date);
                        dailyPlanRepository.saveAndFlush(created);
                        return dailyPlanRepository.findByUserIdAndPlanDateForUpdate(userId, date)
                                .orElse(created);
                    });
        }
    }
}
