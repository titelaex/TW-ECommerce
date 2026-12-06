package com.ecommerce.paymentservice.service;

import com.ecommerce.paymentservice.domain.Payment;
import com.ecommerce.paymentservice.domain.PaymentStatus;
import com.ecommerce.paymentservice.dto.PaymentRequest;
import com.ecommerce.paymentservice.dto.PaymentResponse;
import com.ecommerce.paymentservice.exception.ForbiddenException;
import com.ecommerce.paymentservice.exception.InvalidPaymentStateException;
import com.ecommerce.paymentservice.exception.PaymentNotFoundException;
import com.ecommerce.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.ecommerce.paymentservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.paymentservice.web.UserHeaders.ROLE_CUSTOMER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Teste unitare pentru PaymentService: repository-ul e mock-uit,
 * deci testele nu au nevoie de PostgreSQL.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentServiceTest {

    private static final String BUYER = "buyer-1";
    private static final String BLOCKED = "blocked-user";

    @Mock private PaymentRepository paymentRepository;

    private final FraudCheckService fraudCheckService = new FraudCheckService(new FraudProperties(
            new BigDecimal("50000"), Map.of("RON", BigDecimal.ONE), Set.of(BLOCKED)));

    private PaymentService service;

    /** "Baza de date" a testului: repository-ul mock-uit citeste si scrie aici. */
    private final Map<UUID, Payment> store = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        service = new PaymentService(paymentRepository, fraudCheckService);

        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            ReflectionTestUtils.setField(p, "id", UUID.randomUUID());
            store.put(p.getId(), p);
            return p;
        });
        when(paymentRepository.findById(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.<UUID>getArgument(0))));
        when(paymentRepository.findByOrderId(anyString())).thenAnswer(inv -> store.values().stream()
                .filter(p -> p.getOrderId().equals(inv.getArgument(0)))
                .findFirst());
    }

    private static PaymentRequest request(String orderId, String userId) {
        return new PaymentRequest(orderId, userId, new BigDecimal("100.00"), "RON");
    }

    private Payment storedPayment(UUID id) {
        return store.get(id);
    }

    @Nested
    class ProcessPayment {

        @Test
        void approvedPaymentIsSavedAsSucceededWithTransactionReference() {
            PaymentResponse response = service.processPayment(request("order-1", BUYER));

            assertThat(response.status()).isEqualTo(PaymentStatus.SUCCEEDED);
            assertThat(response.paymentId()).isNotNull();
            assertThat(response.txnRef()).startsWith("TXN-");
            assertThat(response.failureReason()).isNull();
            assertThat(storedPayment(response.paymentId()).getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        }

        @Test
        void eachApprovedPaymentGetsItsOwnTransactionReference() {
            String first = service.processPayment(request("order-1", BUYER)).txnRef();
            String second = service.processPayment(request("order-2", BUYER)).txnRef();

            assertThat(first).isNotEqualTo(second);
        }

        @Test
        void rejectedPaymentIsSavedAsFailedWithReason() {
            PaymentResponse response = service.processPayment(request("order-1", BLOCKED));

            assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
            assertThat(response.failureReason()).isEqualTo("Cont blocat");
            assertThat(response.txnRef()).isNull();
            assertThat(storedPayment(response.paymentId()).getStatus()).isEqualTo(PaymentStatus.FAILED);
        }

        @Test
        void repeatedCallForSameOrderReturnsSamePaymentWithoutSecondCharge() {
            PaymentResponse first = service.processPayment(request("order-1", BUYER));
            PaymentResponse second = service.processPayment(request("order-1", BUYER));

            assertThat(second.paymentId()).isEqualTo(first.paymentId());
            assertThat(second.txnRef()).isEqualTo(first.txnRef());
            verify(paymentRepository, times(1)).saveAndFlush(any(Payment.class));
            assertThat(store).hasSize(1);
        }

        @Test
        void failedOrderStaysFailedWhenCalledAgain() {
            PaymentResponse first = service.processPayment(request("order-1", BLOCKED));
            PaymentResponse second = service.processPayment(request("order-1", BUYER));

            assertThat(second.paymentId()).isEqualTo(first.paymentId());
            assertThat(second.status()).isEqualTo(PaymentStatus.FAILED);
            assertThat(store).hasSize(1);
        }

        /** Doua cereri simultane: a doua pierde la indexul unic si trebuie sa primeasca plata primeia. */
        @Test
        void losingConcurrentInsertReturnsTheWinningPayment() {
            Payment winner = new Payment("order-1", BUYER, new BigDecimal("100.00"), "RON");
            winner.markSucceeded("TXN-winner");
            doReturn(Optional.empty(), Optional.of(winner)).when(paymentRepository).findByOrderId("order-1");
            doThrow(new DataIntegrityViolationException("uq_payments_order_id"))
                    .when(paymentRepository).saveAndFlush(any(Payment.class));

            PaymentResponse response = service.processPayment(request("order-1", BUYER));

            assertThat(response.txnRef()).isEqualTo("TXN-winner");
            assertThat(response.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        }

        @Test
        void integrityErrorWithoutWinningPaymentIsRethrown() {
            doReturn(Optional.empty()).when(paymentRepository).findByOrderId("order-1");
            doThrow(new DataIntegrityViolationException("amount is null"))
                    .when(paymentRepository).saveAndFlush(any(Payment.class));

            assertThatThrownBy(() -> service.processPayment(request("order-1", BUYER)))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    class Refund {

        @Test
        void refundMovesSucceededPaymentToRefunded() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();

            PaymentResponse response = service.refundPayment(id, "comanda anulata");

            assertThat(response.status()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(storedPayment(id).getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        }

        @Test
        void secondRefundReturnsTheRefundedPayment() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();
            service.refundPayment(id, "comanda anulata");

            PaymentResponse response = service.refundPayment(id, "comanda anulata");

            assertThat(response.status()).isEqualTo(PaymentStatus.REFUNDED);
        }

        @Test
        void refundOfFailedPaymentIsRejected() {
            UUID id = service.processPayment(request("order-1", BLOCKED)).paymentId();

            assertThatThrownBy(() -> service.refundPayment(id, "comanda anulata"))
                    .isInstanceOf(InvalidPaymentStateException.class);
            assertThat(storedPayment(id).getStatus()).isEqualTo(PaymentStatus.FAILED);
        }

        @Test
        void refundOfUnknownPaymentIsNotFound() {
            assertThatThrownBy(() -> service.refundPayment(UUID.randomUUID(), "comanda anulata"))
                    .isInstanceOf(PaymentNotFoundException.class);
        }
    }

    @Nested
    class Queries {

        @Test
        void getPaymentByIdReturnsStoredPayment() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();

            assertThat(service.getPaymentById(id).orderId()).isEqualTo("order-1");
        }

        @Test
        void getPaymentByIdOfUnknownPaymentIsNotFound() {
            assertThatThrownBy(() -> service.getPaymentById(UUID.randomUUID()))
                    .isInstanceOf(PaymentNotFoundException.class);
        }

        @Test
        void getPaymentByOrderIdReturnsThatOrdersPayment() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();
            service.processPayment(request("order-2", BUYER));

            assertThat(service.getPaymentByOrderId("order-1").paymentId()).isEqualTo(id);
        }

        @Test
        void getPaymentByOrderIdOfUnknownOrderIsNotFound() {
            assertThatThrownBy(() -> service.getPaymentByOrderId("order-404"))
                    .isInstanceOf(PaymentNotFoundException.class)
                    .hasMessageContaining("order-404");
        }

        @Test
        void historyKeepsTheRepositoryOrder() {
            Payment newer = new Payment("order-2", BUYER, new BigDecimal("20.00"), "RON");
            Payment older = new Payment("order-1", BUYER, new BigDecimal("10.00"), "RON");
            when(paymentRepository.findByUserIdOrderByCreatedAtDesc(BUYER)).thenReturn(List.of(newer, older));

            List<String> orderIds = service.getPaymentsByUserId(BUYER).stream()
                    .map(PaymentResponse::orderId)
                    .toList();

            assertThat(orderIds).containsExactly("order-2", "order-1");
        }
    }

    @Nested
    class AccessForUser {

        @Test
        void ownerCanSeeOwnPayment() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();

            assertThat(service.getPaymentForUser(id, BUYER, ROLE_CUSTOMER).paymentId()).isEqualTo(id);
        }

        @Test
        void adminCanSeeAnyPayment() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();

            assertThat(service.getPaymentForUser(id, "admin-1", ROLE_ADMIN).paymentId()).isEqualTo(id);
        }

        @Test
        void otherCustomerIsForbidden() {
            UUID id = service.processPayment(request("order-1", BUYER)).paymentId();

            assertThatThrownBy(() -> service.getPaymentForUser(id, "buyer-2", ROLE_CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void unknownPaymentIsNotFound() {
            assertThatThrownBy(() -> service.getPaymentForUser(UUID.randomUUID(), BUYER, ROLE_CUSTOMER))
                    .isInstanceOf(PaymentNotFoundException.class);
        }
    }
}
