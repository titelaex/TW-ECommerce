package com.ecommerce.cartservice.dto;

import com.ecommerce.cartservice.service.CartService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record UpdateQuantityRequest(@Min(1) @Max(CartService.MAX_QUANTITY) int quantity) {
}
