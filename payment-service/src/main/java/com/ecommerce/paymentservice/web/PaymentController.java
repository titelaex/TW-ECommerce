package com.ecommerce.paymentservice.web;

import com.ecommerce.paymentservice.dto.PaymentResponse;
import com.ecommerce.paymentservice.service.PaymentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static com.ecommerce.paymentservice.web.UserHeaders.USER_ID;
import static com.ecommerce.paymentservice.web.UserHeaders.USER_ROLE;

/** Endpoint-urile pentru client, rutate de api-gateway pe /api/payments/**. */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /** Istoricul platilor userului curent, cele mai noi primele. */
    @GetMapping("/my-history")
    public List<PaymentResponse> getMyPayments(@RequestHeader(USER_ID) String userId) {
        return paymentService.getPaymentsByUserId(userId);
    }

    /** Detaliile unei plati: doar cumparatorul care a facut-o sau un admin. */
    @GetMapping("/{id}")
    public PaymentResponse getPayment(@PathVariable UUID id,
                                      @RequestHeader(USER_ID) String userId,
                                      @RequestHeader(USER_ROLE) String role) {
        return paymentService.getPaymentForUser(id, userId, role);
    }
}
