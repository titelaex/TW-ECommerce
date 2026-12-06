package com.ecommerce.cartservice.dto;

import com.ecommerce.cartservice.service.CartService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AddItemRequest(
        @NotNull UUID productId,
        @Min(1) @Max(CartService.MAX_QUANTITY) int quantity
) {
}
