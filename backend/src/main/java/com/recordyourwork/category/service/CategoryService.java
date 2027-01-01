package com.recordyourwork.category.service;

import com.recordyourwork.category.dto.CategoryDto;
import com.recordyourwork.category.dto.CreateCategoryRequest;
import com.recordyourwork.category.entity.Category;
import com.recordyourwork.category.repository.CategoryRepository;
import com.recordyourwork.common.ResourceNotFoundException;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService implements ApplicationRunner {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedDefault("Work", "#2459A6");
        seedDefault("Study & Research", "#0EA5E9");
        seedDefault("Personal", "#16A34A");
        seedDefault("Health & Fitness", "#F59E0B");
        seedDefault("Meetings", "#8B5CF6");
        seedDefault("Travel & Break", "#64748B");
    }

    public List<CategoryDto> listForUser(Long userId) {
        return categoryRepository.findActiveForUser(userId).stream()
                .map(c -> new CategoryDto(c.getCategoryId(), c.getCategoryName(), c.getColorCode(), c.getUserId() == null))
                .toList();
    }

    @Transactional
    public CategoryDto create(Long userId, CreateCategoryRequest request) {
        Category cat = new Category();
        cat.setUserId(userId);
        cat.setCategoryName(request.categoryName().trim());
        cat.setColorCode(request.colorCode() != null ? request.colorCode() : "#2459A6");
        cat.setActive(true);
        cat = categoryRepository.save(cat);
        return new CategoryDto(cat.getCategoryId(), cat.getCategoryName(), cat.getColorCode(), false);
    }

    public Category resolveAccessibleCategory(Long categoryId, Long userId) {
        if (categoryId == null) {
            return null;
        }
        return categoryRepository.findAccessibleById(categoryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
    }

    private void seedDefault(String name, String color) {
        if (!categoryRepository.existsByUserIdIsNullAndCategoryNameIgnoreCase(name)) {
            Category c = new Category();
            c.setUserId(null);
            c.setCategoryName(name);
            c.setColorCode(color);
            c.setActive(true);
            categoryRepository.save(c);
        }
    }
}
