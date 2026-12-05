package com.ecommerce.productservice.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record CreateCategoryRequest(
        @NotBlank String name,
        String slug,
        UUID parentId
) {
}