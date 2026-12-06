package com.ecommerce.inventoryservice.dto;

import jakarta.validation.constraints.Min;

public record UpdateStockRequest(
        @Min(0) int stockQuantity
) {
}