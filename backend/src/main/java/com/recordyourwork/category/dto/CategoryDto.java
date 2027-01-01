package com.recordyourwork.category.dto;

public record CategoryDto(
        Long categoryId,
        String categoryName,
        String colorCode,
        boolean systemDefault
) {
}
