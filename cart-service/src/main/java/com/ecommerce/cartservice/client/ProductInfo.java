package com.ecommerce.cartservice.client;

import java.math.BigDecimal;
import java.util.UUID;

/** Campurile din raspunsul GET /internal/products/{id} de care are nevoie cosul. */
public record ProductInfo(UUID id, String title, BigDecimal price, String sellerId, boolean active) {
}
