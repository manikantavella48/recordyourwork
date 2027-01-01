package com.recordyourwork.category.repository;

import com.recordyourwork.category.entity.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    @Query("SELECT c FROM Category c WHERE c.active = true AND (c.userId IS NULL OR c.userId = :userId) ORDER BY c.categoryId ASC")
    List<Category> findActiveForUser(@Param("userId") Long userId);

    @Query("SELECT c FROM Category c WHERE c.categoryId = :categoryId AND (c.userId IS NULL OR c.userId = :userId)")
    Optional<Category> findAccessibleById(@Param("categoryId") Long categoryId, @Param("userId") Long userId);

    boolean existsByUserIdIsNullAndCategoryNameIgnoreCase(String categoryName);
}
