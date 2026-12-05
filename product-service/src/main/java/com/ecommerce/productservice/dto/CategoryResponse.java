package com.ecommerce.productservice.dto;

import com.ecommerce.productservice.domain.Category;

import java.util.UUID;

public record CategoryResponse(
        UUID id,
        String name,
        String slug,
        UUID parentId,
        boolean leaf
) {
    public static CategoryResponse from(Category category, boolean leaf) {
        UUID parentId = category.getParent() != null ? category.getParent().getId() : null;
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getSlug(),
                parentId,
                leaf
        );
    }
}