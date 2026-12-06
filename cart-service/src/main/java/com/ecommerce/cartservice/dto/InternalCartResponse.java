package com.ecommerce.cartservice.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Cosul in forma citita de order-service la checkout (docs/order-notification-architecture.md, 2.6).
 * available = false: produsul a fost sters intre timp, deci nu mai poate fi comandat.
 */
public record InternalCartResponse(String userId, List<Item> items) {

    public record Item(UUID productId, String sellerId, String productName, BigDecimal unitPrice, int quantity,
                       boolean available) {
    }

    public static InternalCartResponse from(CartResponse cart) {
        return new InternalCartResponse(cart.userId(), cart.items().stream()
                .map(i -> new Item(i.productId(), i.sellerId(), i.name(), i.price(), i.quantity(), i.available()))
                .toList());
    }
}
