package com.ecommerce.orderservice.client;

import com.ecommerce.orderservice.client.dto.ClientDtos.PaymentRequest;
import com.ecommerce.orderservice.client.dto.ClientDtos.PaymentResponse;
import com.ecommerce.orderservice.client.dto.ClientDtos.RefundRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Component
public class PaymentClient {

    private final RestClient restClient;

    public PaymentClient(RestClient.Builder loadBalancedBuilder) {
        this.restClient = loadBalancedBuilder.baseUrl("http://payment-service").build();
    }

    public PaymentResponse pay(PaymentRequest request) {
        return restClient.post()
                .uri("/internal/payments")
                .body(request)
                .retrieve()
                .body(PaymentResponse.class);
    }

    /** Plata unei comenzi sau null daca payment-service nu are niciuna. */
    public PaymentResponse findByOrder(UUID orderId) {
        try {
            return restClient.get()
                    .uri("/internal/payments/orders/{orderId}", orderId)
                    .retrieve()
                    .body(PaymentResponse.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    /** Inapoiaza banii. Idempotent: o plata deja rambursata ramane REFUNDED. */
    public void refund(String paymentId, String reason) {
        restClient.post()
                .uri("/internal/payments/{id}/refund", paymentId)
                .body(new RefundRequest(reason))
                .retrieve()
                .toBodilessEntity();
    }
}
