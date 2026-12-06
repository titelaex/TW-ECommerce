package com.ecommerce.inventoryservice.dto;

import com.ecommerce.inventoryservice.domain.InventoryItem;

import java.time.Instant;

public record InventoryResponse(
        String productId,
        String sellerId,
        int stockQuantity,
        int reservedQuantity,
        int availableQuantity,
        Instant updatedAt
) {
    public static InventoryResponse from(InventoryItem item) {
        return new InventoryResponse(
                item.getProductId(),
                item.getSellerId(),
                item.getStockQuantity(),
                item.getReservedQuantity(),
                item.availableQuantity(),
                item.getUpdatedAt()
        );
    }
}