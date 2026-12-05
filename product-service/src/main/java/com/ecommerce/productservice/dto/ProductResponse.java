package com.ecommerce.productservice.dto;

import com.ecommerce.productservice.domain.Product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        String title,
        String description,
        BigDecimal price,
        String sellerId,
        UUID categoryId,
        String categoryName,
        List<String> imageUrls,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getTitle(),
                product.getDescription(),
                product.getPrice(),
                product.getSellerId(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                List.copyOf(product.getImageUrls()),
                product.isActive(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}