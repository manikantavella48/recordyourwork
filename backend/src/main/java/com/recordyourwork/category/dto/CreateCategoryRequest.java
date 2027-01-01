package com.recordyourwork.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateCategoryRequest(
        @NotBlank(message = "Category name is required")
        @Size(max = 100, message = "Category name must not exceed 100 characters")
        String categoryName,

        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Color code must be a 6-digit hex color")
        String colorCode
) {
}
