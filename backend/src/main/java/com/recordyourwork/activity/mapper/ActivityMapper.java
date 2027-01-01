package com.recordyourwork.activity.mapper;

import com.recordyourwork.activity.dto.ActivityResponse;
import com.recordyourwork.activity.entity.Activity;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.category.repository.CategoryRepository;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ActivityMapper {

    private final CategoryRepository categoryRepository;

    public ActivityMapper(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public ActivityResponse toResponse(Activity activity, Map<Long, Category> categoryCache) {
        Category cat = null;
        if (activity.getCategoryId() != null) {
            cat = categoryCache.computeIfAbsent(activity.getCategoryId(),
                    id -> categoryRepository.findById(id).orElse(null));
        }
        int plannedMinutes = (int) Math.max(0,
                Duration.between(activity.getStartTime(), activity.getEndTime()).toMinutes());

        return new ActivityResponse(
                activity.getActivityId(),
                activity.getActivityUuid(),
                activity.getUserId(),
                activity.getPlanId(),
                activity.getCategoryId(),
                cat != null ? cat.getCategoryName() : null,
                cat != null ? cat.getColorCode() : null,
                activity.getTitle(),
                activity.getDescription(),
                activity.getActivityDate(),
                activity.getStartTime(),
                activity.getEndTime(),
                activity.getStartDatetime(),
                activity.getEndDatetime(),
                plannedMinutes,
                activity.getActualStart(),
                activity.getActualEnd(),
                activity.getActualDurationMinutes(),
                activity.getCompletedAt(),
                activity.getPriority(),
                activity.getStatus(),
                activity.getCompletionPercentage(),
                activity.getRemarks(),
                activity.getVersion(),
                activity.getCreatedAt(),
                activity.getUpdatedAt(),
                activity.getDeletedAt()
        );
    }

    public Map<Long, Category> preloadCategories(Long userId) {
        return categoryRepository.findActiveForUser(userId).stream()
                .collect(Collectors.toMap(Category::getCategoryId, c -> c, (a, b) -> a));
    }
}
