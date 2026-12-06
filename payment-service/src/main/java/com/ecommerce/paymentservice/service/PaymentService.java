package com.ecommerce.paymentservice.service;

import com.ecommerce.paymentservice.domain.Payment;
import com.ecommerce.paymentservice.domain.PaymentStatus;
import com.ecommerce.paymentservice.dto.PaymentRequest;
import com.ecommerce.paymentservice.dto.PaymentResponse;
import com.ecommerce.paymentservice.exception.ForbiddenException;
import com.ecommerce.paymentservice.exception.PaymentNotFoundException;
import com.ecommerce.paymentservice.repository.PaymentRepository;
import com.ecommerce.paymentservice.service.FraudCheckService.FraudCheckResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.ecommerce.paymentservice.web.UserHeaders.ROLE_ADMIN;

/**
 * Plata e simulata: nu exista un procesator extern, decizia o ia FraudCheckService.
 * O comanda are o singura plata (index unic pe orderId), deci un retry din order-service
 * primeste plata deja facuta, fara o a doua debitare.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository paymentRepository;
    private final FraudCheckService fraudCheckService;

    public PaymentService(PaymentRepository paymentRepository, FraudCheckService fraudCheckService) {
        this.paymentRepository = paymentRepository;
        this.fraudCheckService = fraudCheckService;
    }

    /** Fara @Transactional: daca insert-ul pierde la indexul unic, recitirea trebuie sa ruleze intr-o tranzactie noua. */
    public PaymentResponse processPayment(PaymentRequest req) {
        return paymentRepository.findByOrderId(req.orderId())
                .map(PaymentResponse::from)
                .orElseGet(() -> createPayment(req));
    }

    private PaymentResponse createPayment(PaymentRequest req) {
        Payment payment = new Payment(req.orderId(), req.userId(), req.amount(), req.currency());
        FraudCheckResult fraudCheck = fraudCheckService.evaluate(req);
        if (fraudCheck.isApproved()) {
            payment.markSucceeded("TXN-" + UUID.randomUUID());
        } else {
            payment.markFailed(fraudCheck.rejectionReason());
            log.info("Plata pentru comanda {} a fost refuzata: {}", req.orderId(), fraudCheck.rejectionReason());
        }
        try {
            return PaymentResponse.from(paymentRepository.saveAndFlush(payment));
        } catch (DataIntegrityViolationException e) {
            // O alta cerere pentru aceeasi comanda a ajuns prima la indexul unic: returnam plata ei.
            return paymentRepository.findByOrderId(req.orderId())
                    .map(PaymentResponse::from)
                    .orElseThrow(() -> e);
        }
    }

    /** Apelat de order-service la anularea unei comenzi platite. Un al doilea refund nu e o eroare. */
    @Transactional
    public PaymentResponse refundPayment(UUID id, String reason) {
        Payment payment = load(id);
        if (payment.getStatus() != PaymentStatus.REFUNDED) {
            payment.markRefunded();
            log.info("Plata {} a fost rambursata. Motiv: {}", id, reason);
        }
        return PaymentResponse.from(payment);
    }

    public PaymentResponse getPaymentById(UUID id) {
        return PaymentResponse.from(load(id));
    }

    /** Pentru client (prin gateway): plata o vede doar cumparatorul care a facut-o sau un admin. */
    public PaymentResponse getPaymentForUser(UUID id, String userId, String role) {
        Payment payment = load(id);
        if (!payment.getUserId().equals(userId) && !ROLE_ADMIN.equals(role)) {
            throw new ForbiddenException("Nu ai acces la aceasta plata");
        }
        return PaymentResponse.from(payment);
    }

    public PaymentResponse getPaymentByOrderId(String orderId) {
        return paymentRepository.findByOrderId(orderId)
                .map(PaymentResponse::from)
                .orElseThrow(() -> new PaymentNotFoundException(orderId));
    }

    public List<PaymentResponse> getPaymentsByUserId(String userId) {
        return paymentRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    private Payment load(UUID id) {
        return paymentRepository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }
}
