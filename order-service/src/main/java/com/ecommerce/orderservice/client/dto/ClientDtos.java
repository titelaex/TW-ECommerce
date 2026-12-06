package com.ecommerce.orderservice.client.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Contractele cu celelalte servicii (doar campurile citite de order-service).
 */
public final class ClientDtos {

    private ClientDtos() {
    }

    // ---- cart-service ----
    public record CartResponse(String userId, List<CartItem> items) {
    }

    /** available = false: produsul a fost sters sau dezactivat dupa ce a fost pus in cos. */
    public record CartItem(String productId, String sellerId, String productName, BigDecimal unitPrice, int quantity,
                           Boolean available) {
        public boolean unavailable() {
            return Boolean.FALSE.equals(available);
        }
    }

    // ---- inventory-service ----
    public record ReservationRequest(UUID orderId, List<ReservationItem> items) {
    }

    public record ReservationItem(String productId, int quantity) {
    }

    public record ReservationResponse(String reservationId) {
    }

    // ---- payment-service ----
    public record PaymentRequest(UUID orderId, String userId, BigDecimal amount, String currency) {
    }

    public record PaymentResponse(String paymentId, String status, String failureReason) {

        public boolean succeeded() {
            return "SUCCEEDED".equals(status);
        }
    }

    public record RefundRequest(String reason) {
    }

    // ---- notification-service ----
    public record NotificationRequest(String userId, String type, Map<String, String> data) {
    }
}
