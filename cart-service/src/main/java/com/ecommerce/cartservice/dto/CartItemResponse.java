package com.ecommerce.cartservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * available = false daca produsul a fost sters sau dezactivat intre timp.
 * priceChanged = true daca pretul din product-service difera de cel din cos (currentPrice).
 */
public record CartItemResponse(
        UUID productId,
        String sellerId,
        String name,
        BigDecimal price,
        int quantity,
        BigDecimal subtotal,
        boolean available,
        boolean priceChanged,
        BigDecimal currentPrice
) {
}
