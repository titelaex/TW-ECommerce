package com.ecommerce.orderservice.service;

import com.ecommerce.orderservice.client.CartClient;
import com.ecommerce.orderservice.client.InventoryClient;
import com.ecommerce.orderservice.client.NotificationClient;
import com.ecommerce.orderservice.client.PaymentClient;
import com.ecommerce.orderservice.client.dto.ClientDtos.CartItem;
import com.ecommerce.orderservice.client.dto.ClientDtos.CartResponse;
import com.ecommerce.orderservice.client.dto.ClientDtos.PaymentRequest;
import com.ecommerce.orderservice.client.dto.ClientDtos.PaymentResponse;
import com.ecommerce.orderservice.client.dto.ClientDtos.ReservationRequest;
import com.ecommerce.orderservice.client.dto.ClientDtos.ReservationResponse;
import com.ecommerce.orderservice.domain.Order;
import com.ecommerce.orderservice.domain.OrderItem;
import com.ecommerce.orderservice.domain.OrderStatus;
import com.ecommerce.orderservice.domain.ShippingAddress;
import com.ecommerce.orderservice.dto.CheckoutRequest;
import com.ecommerce.orderservice.dto.CheckoutRequest.AddressDto;
import com.ecommerce.orderservice.dto.OrderResponse;
import com.ecommerce.orderservice.exception.EmptyCartException;
import com.ecommerce.orderservice.exception.ForbiddenException;
import com.ecommerce.orderservice.exception.InvalidOrderStateException;
import com.ecommerce.orderservice.exception.OrderNotFoundException;
import com.ecommerce.orderservice.exception.OutOfStockException;
import com.ecommerce.orderservice.exception.ProductUnavailableException;
import com.ecommerce.orderservice.exception.ServiceUnavailableException;
import com.ecommerce.orderservice.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static com.ecommerce.orderservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.orderservice.web.UserHeaders.ROLE_CUSTOMER;
import static com.ecommerce.orderservice.web.UserHeaders.ROLE_SELLER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Teste unitare pentru OrderService: repository-ul si clientii REST sunt mock-uiti,
 * deci testele nu au nevoie de PostgreSQL si nici de celelalte microservicii.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderServiceTest {

    private static final String BUYER = "buyer-1";
    private static final String SELLER = "seller-1";

    @Mock private OrderRepository orderRepository;
    @Mock private CartClient cartClient;
    @Mock private InventoryClient inventoryClient;
    @Mock private PaymentClient paymentClient;
    @Mock private NotificationClient notificationClient;
    @Mock private TransactionTemplate tx;

    private OrderService service;

    /** "Baza de date" a testului: repository-ul mock-uit citeste si scrie aici. */
    private final Map<UUID, Order> store = new HashMap<>();

    private final CheckoutRequest checkoutRequest = new CheckoutRequest(
            new AddressDto("Ion Popescu", "0712345678", "Str. Lunga 1", "Brasov", "Brasov", "500001"));

    @BeforeEach
    void setUp() {
        service = new OrderService(orderRepository, cartClient, inventoryClient, paymentClient,
                notificationClient, tx, "RON");

        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            if (o.getId() == null) {
                ReflectionTestUtils.setField(o, "id", UUID.randomUUID());
            }
            store.put(o.getId(), o);
            return o;
        });
        when(orderRepository.findById(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.<UUID>getArgument(0))));
        when(orderRepository.findWithItemsById(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.<UUID>getArgument(0))));
        when(orderRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());

        // TransactionTemplate mock-uit: ruleaza direct codul din "tranzactie"
        doAnswer(inv -> {
            inv.<Consumer<TransactionStatus>>getArgument(0).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
    }

    private static CartResponse cartWith(CartItem... items) {
        return new CartResponse(BUYER, List.of(items));
    }

    private static CartItem item(String productId, String price, int qty) {
        return new CartItem(productId, SELLER, "Produs " + productId, new BigDecimal(price), qty, true);
    }

    private void cartAndStockAreFine() {
        when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
        when(inventoryClient.reserve(any())).thenReturn(new ReservationResponse("res-1"));
    }

    /** O comanda existenta, adusa in starea ceruta prin tranzitii valide. */
    private Order existingOrder(String owner, OrderStatus... path) {
        Order order = new Order(owner, "RON", new ShippingAddress("A", "B", "C", "D", "E", "F"), null);
        order.addItem(new OrderItem("p1", SELLER, "Produs p1", new BigDecimal("10.00"), 2));
        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
        for (OrderStatus s : path) {
            order.changeStatus(s);
        }
        order.setReservationId("res-1");
        store.put(order.getId(), order);
        return order;
    }

    @Nested
    class Checkout {

        @Test
        void happyPathConfirmsOrderClearsCartAndNotifies() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.50", 2), item("p2", "5.00", 1)));
            when(inventoryClient.reserve(any())).thenReturn(new ReservationResponse("res-1"));
            when(paymentClient.pay(any())).thenReturn(new PaymentResponse("pay-1", "SUCCEEDED", null));

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(result.totalAmount()).isEqualByComparingTo("26.00");
            assertThat(result.currency()).isEqualTo("RON");
            assertThat(result.items()).hasSize(2);
            Order saved = store.get(result.id());
            assertThat(saved.getPaymentId()).isEqualTo("pay-1");
            assertThat(saved.getReservationId()).isEqualTo("res-1");
            assertThat(saved.getShippingAddress().getCity()).isEqualTo("Brasov");

            ArgumentCaptor<ReservationRequest> reservation = ArgumentCaptor.forClass(ReservationRequest.class);
            verify(inventoryClient).reserve(reservation.capture());
            assertThat(reservation.getValue().orderId()).isEqualTo(result.id());
            assertThat(reservation.getValue().items()).hasSize(2);

            ArgumentCaptor<PaymentRequest> payment = ArgumentCaptor.forClass(PaymentRequest.class);
            verify(paymentClient).pay(payment.capture());
            assertThat(payment.getValue().amount()).isEqualByComparingTo("26.00");

            verify(inventoryClient).confirm("res-1");
            verify(cartClient).clearCart(BUYER);
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_CONFIRMED"), anyMap());
        }

        @Test
        void sameIdempotencyKeyReturnsExistingOrderWithoutNewCheckout() {
            Order existing = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);
            when(orderRepository.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

            OrderResponse result = service.checkout(BUYER, checkoutRequest, "key-1");

            assertThat(result.id()).isEqualTo(existing.getId());
            verifyNoInteractions(cartClient, inventoryClient, paymentClient);
        }

        @Test
        void newIdempotencyKeyIsStoredOnOrder() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
            when(inventoryClient.reserve(any())).thenReturn(new ReservationResponse("res-1"));
            when(paymentClient.pay(any())).thenReturn(new PaymentResponse("pay-1", "SUCCEEDED", null));

            OrderResponse result = service.checkout(BUYER, checkoutRequest, "key-2");

            assertThat(store.get(result.id()).getIdempotencyKey()).isEqualTo("key-2");
        }

        @Test
        void emptyCartIsRejectedBeforeCreatingAnOrder() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith());

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, null))
                    .isInstanceOf(EmptyCartException.class);
            verify(orderRepository, never()).save(any());
        }

        @Test
        void missingCartIsTreatedAsEmpty() {
            when(cartClient.getCart(BUYER)).thenReturn(null);

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, null))
                    .isInstanceOf(EmptyCartException.class);
        }

        @Test
        void cartServiceDownGives503AndNoOrder() {
            when(cartClient.getCart(BUYER)).thenThrow(new ResourceAccessException("Connection refused"));

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, null))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasMessageContaining("cart-service");
            verify(orderRepository, never()).save(any());
        }

        @Test
        void outOfStockRejectsOrderAndNotifies() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 5)));
            when(inventoryClient.reserve(any())).thenThrow(new OutOfStockException("p1"));

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, null))
                    .isInstanceOf(OutOfStockException.class);

            Order order = store.values().iterator().next();
            assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
            assertThat(order.getFailureReason()).contains("p1");
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_REJECTED"), anyMap());
            verifyNoInteractions(paymentClient);
        }

        @Test
        void inventoryServiceDownRejectsOrderInsteadOfLeavingItPending() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
            when(inventoryClient.reserve(any())).thenThrow(new ResourceAccessException("timeout"));

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, null))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasMessageContaining("inventory-service");

            Order order = store.values().iterator().next();
            assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
            verifyNoInteractions(paymentClient);
        }

        @Test
        void failedPaymentReleasesStock() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
            when(inventoryClient.reserve(any())).thenReturn(new ReservationResponse("res-1"));
            when(paymentClient.pay(any())).thenReturn(new PaymentResponse("pay-1", "FAILED", "Card refuzat"));

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.PAYMENT_FAILED);
            assertThat(result.failureReason()).isEqualTo("Card refuzat");
            verify(inventoryClient).release("res-1");
            verify(inventoryClient, never()).confirm(anyString());
            verify(cartClient, never()).clearCart(anyString());
            verify(notificationClient).notify(eq(BUYER), eq("PAYMENT_FAILED"), anyMap());
        }

        @Test
        void paymentServiceDownIsTreatedAsFailedPayment() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
            when(inventoryClient.reserve(any())).thenReturn(new ReservationResponse("res-1"));
            when(paymentClient.pay(any())).thenThrow(new ResourceAccessException("Connection refused"));

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.PAYMENT_FAILED);
            assertThat(result.failureReason()).isEqualTo("payment-service indisponibil");
            verify(inventoryClient).release("res-1");
        }

        @Test
        void cartThatCannotBeClearedDoesNotBreakAPaidOrder() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
            when(inventoryClient.reserve(any())).thenReturn(new ReservationResponse("res-1"));
            when(paymentClient.pay(any())).thenReturn(new PaymentResponse("pay-1", "SUCCEEDED", null));
            doThrow(new ResourceAccessException("down")).when(cartClient).clearCart(BUYER);

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.CONFIRMED);
        }

        @Test
        void idempotencyKeyOfAnotherUserDoesNotRevealTheirOrder() {
            Order foreign = existingOrder("buyer-2", OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);
            when(orderRepository.findByIdempotencyKey("key-1")).thenReturn(Optional.of(foreign));

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, "key-1"))
                    .isInstanceOf(ForbiddenException.class);
        }

        /** Dublu-click: ambele cereri trec de prima verificare, dar doar una salveaza comanda. */
        @Test
        void parallelCheckoutWithSameKeyReturnsTheOrderThatWon() {
            Order winner = existingOrder(BUYER);
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1)));
            when(orderRepository.findByIdempotencyKey("key-1")).thenReturn(Optional.empty(), Optional.of(winner));
            doThrow(new DataIntegrityViolationException("idempotency_key")).when(orderRepository).save(any());

            OrderResponse result = service.checkout(BUYER, checkoutRequest, "key-1");

            assertThat(result.id()).isEqualTo(winner.getId());
            verifyNoInteractions(inventoryClient, paymentClient);
        }

        @Test
        void productDeletedMeanwhileCannotBeOrdered() {
            when(cartClient.getCart(BUYER)).thenReturn(cartWith(item("p1", "10.00", 1),
                    new CartItem("p2", SELLER, "Cana stearsa", new BigDecimal("5.00"), 1, false)));

            assertThatThrownBy(() -> service.checkout(BUYER, checkoutRequest, null))
                    .isInstanceOf(ProductUnavailableException.class).hasMessageContaining("Cana stearsa");
            verify(orderRepository, never()).save(any());
        }

        /** Raspunsul platii s-a pierdut (timeout), dar banii au fost luati: comanda e platita. */
        @Test
        void lostPaymentResponseIsCheckedBeforeTreatingItAsFailed() {
            cartAndStockAreFine();
            when(paymentClient.pay(any())).thenThrow(new ResourceAccessException("Read timed out"));
            when(paymentClient.findByOrder(any())).thenReturn(new PaymentResponse("pay-1", "SUCCEEDED", null));

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(store.get(result.id()).getPaymentId()).isEqualTo("pay-1");
            verify(inventoryClient, never()).release(anyString());
        }

        @Test
        void paidOrderIsConfirmedEvenIfInventoryGoesDownAfterPayment() {
            cartAndStockAreFine();
            when(paymentClient.pay(any())).thenReturn(new PaymentResponse("pay-1", "SUCCEEDED", null));
            doThrow(new ResourceAccessException("down")).when(inventoryClient).confirm("res-1");

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(store.get(result.id()).getPaymentId()).isEqualTo("pay-1");
        }

        @Test
        void failedPaymentIsRecordedEvenIfStockCannotBeReleased() {
            cartAndStockAreFine();
            when(paymentClient.pay(any())).thenReturn(new PaymentResponse("pay-1", "FAILED", "Card refuzat"));
            doThrow(new ResourceAccessException("down")).when(inventoryClient).release("res-1");

            assertThat(service.checkout(BUYER, checkoutRequest, null).status()).isEqualTo(OrderStatus.PAYMENT_FAILED);
        }

        @Test
        void orderCancelledDuringPaymentIsRefunded() {
            cartAndStockAreFine();
            when(paymentClient.pay(any())).thenAnswer(inv -> {
                store.get(inv.<PaymentRequest>getArgument(0).orderId()).changeStatus(OrderStatus.CANCELLED);
                return new PaymentResponse("pay-1", "SUCCEEDED", null);
            });

            OrderResponse result = service.checkout(BUYER, checkoutRequest, null);

            assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
            verify(paymentClient).refund(eq("pay-1"), anyString());
            verify(notificationClient, never()).notify(anyString(), eq("ORDER_CONFIRMED"), anyMap());
        }
    }

    @Nested
    class Reading {

        @Test
        void historyReturnsBuyersOrdersAsDtos() {
            Order order = existingOrder(BUYER);
            var pageable = PageRequest.of(0, 10);
            when(orderRepository.findByUserId(BUYER, pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

            Page<OrderResponse> page = service.getHistory(BUYER, pageable);

            assertThat(page.getTotalElements()).isEqualTo(1);
            assertThat(page.getContent().getFirst().id()).isEqualTo(order.getId());
            assertThat(page.getContent().getFirst().items().getFirst().productId()).isEqualTo("p1");
        }

        @Test
        void ownerCanSeeOrder() {
            Order order = existingOrder(BUYER);

            assertThat(service.getOrder(order.getId(), BUYER, ROLE_CUSTOMER).userId()).isEqualTo(BUYER);
        }

        @Test
        void adminCanSeeAnyOrder() {
            Order order = existingOrder(BUYER);

            assertThat(service.getOrder(order.getId(), "admin-1", ROLE_ADMIN).id()).isEqualTo(order.getId());
        }

        @Test
        void sellerCanSeeOrderWithTheirProducts() {
            Order order = existingOrder(BUYER);

            assertThat(service.getOrder(order.getId(), SELLER, ROLE_SELLER).id()).isEqualTo(order.getId());
        }

        @Test
        void otherSellerCannotSeeOrder() {
            Order order = existingOrder(BUYER);

            assertThatThrownBy(() -> service.getOrder(order.getId(), "seller-2", ROLE_SELLER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void otherCustomerCannotSeeOrder() {
            Order order = existingOrder(BUYER);

            assertThatThrownBy(() -> service.getOrder(order.getId(), "buyer-2", ROLE_CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void unknownOrderGives404() {
            UUID id = UUID.randomUUID();

            assertThatThrownBy(() -> service.getOrder(id, BUYER, ROLE_CUSTOMER))
                    .isInstanceOf(OrderNotFoundException.class)
                    .hasMessageContaining(id.toString());
        }
    }

    @Nested
    class Cancel {

        @Test
        void ownerCancelsReservedOrderAndStockIsReleased() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED);

            OrderResponse result = service.cancel(order.getId(), BUYER, ROLE_CUSTOMER);

            assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
            verify(inventoryClient).returnToStock("res-1");
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_CANCELLED"), anyMap());
        }

        @Test
        void adminCancelsConfirmedOrderWithoutReleasingReservation() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);

            OrderResponse result = service.cancel(order.getId(), "admin-1", ROLE_ADMIN);

            assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
            verify(inventoryClient, never()).release(anyString());
        }

        @Test
        void cancellingAPaidOrderRefundsTheBuyerAndReturnsTheStock() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);
            order.setPaymentId("pay-1");

            OrderResponse result = service.cancel(order.getId(), BUYER, ROLE_CUSTOMER);

            assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
            verify(paymentClient).refund(eq("pay-1"), anyString());
            verify(inventoryClient).returnToStock("res-1");
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_CANCELLED"), anyMap());
        }

        /** Fara refund comanda ramane platita, ca anularea sa poata fi reincercata. */
        @Test
        void orderStaysConfirmedWhenRefundFails() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);
            order.setPaymentId("pay-1");
            doThrow(new ResourceAccessException("down")).when(paymentClient).refund(anyString(), anyString());

            assertThatThrownBy(() -> service.cancel(order.getId(), BUYER, ROLE_CUSTOMER))
                    .isInstanceOf(ServiceUnavailableException.class).hasMessageContaining("payment-service");
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
            verifyNoInteractions(inventoryClient);
        }

        @Test
        void refundedOrderIsCancelledEvenIfStockCannotBeReturned() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);
            order.setPaymentId("pay-1");
            doThrow(new ResourceAccessException("down")).when(inventoryClient).returnToStock("res-1");

            assertThat(service.cancel(order.getId(), BUYER, ROLE_CUSTOMER).status()).isEqualTo(OrderStatus.CANCELLED);
        }

        /** order-service a cazut intre plata si confirmare: comanda nu stie ca e platita, payment-service stie. */
        @Test
        void interruptedCheckoutThatWasPaidIsRefundedOnCancel() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED);
            when(paymentClient.findByOrder(order.getId())).thenReturn(new PaymentResponse("pay-9", "SUCCEEDED", null));

            service.cancel(order.getId(), BUYER, ROLE_CUSTOMER);

            verify(paymentClient).refund(eq("pay-9"), anyString());
            verify(inventoryClient).returnToStock("res-1");
        }

        /** Banii au fost inapoiati, deci comanda nu are voie sa mai poata deveni CONFIRMED din checkout-ul paralel. */
        @Test
        void refundedReservedOrderIsCancelledEvenIfInventoryIsDown() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED);
            when(paymentClient.findByOrder(order.getId())).thenReturn(new PaymentResponse("pay-9", "SUCCEEDED", null));
            doThrow(new ResourceAccessException("down")).when(inventoryClient).release(anyString());
            doThrow(new ResourceAccessException("down")).when(inventoryClient).returnToStock(anyString());

            assertThat(service.cancel(order.getId(), BUYER, ROLE_CUSTOMER).status()).isEqualTo(OrderStatus.CANCELLED);
        }

        @Test
        void pendingOrderIsCancelledWithoutCallingInventory() {
            Order order = existingOrder(BUYER);

            assertThat(service.cancel(order.getId(), BUYER, ROLE_CUSTOMER).status()).isEqualTo(OrderStatus.CANCELLED);
            verifyNoInteractions(inventoryClient);
        }

        @Test
        void otherUserCannotCancel() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED);

            assertThatThrownBy(() -> service.cancel(order.getId(), "buyer-2", ROLE_CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.STOCK_RESERVED);
        }

        @Test
        void shippedOrderCannotBeCancelled() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED, OrderStatus.SHIPPED);

            assertThatThrownBy(() -> service.cancel(order.getId(), BUYER, ROLE_CUSTOMER))
                    .isInstanceOf(InvalidOrderStateException.class);
            verifyNoInteractions(paymentClient, inventoryClient);
        }
    }

    @Nested
    class UpdateStatus {

        @Test
        void sellerShipsOrderWithTheirProducts() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);

            OrderResponse result = service.updateStatus(order.getId(), OrderStatus.SHIPPED, SELLER, ROLE_SELLER);

            assertThat(result.status()).isEqualTo(OrderStatus.SHIPPED);
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_SHIPPED"), anyMap());
        }

        @Test
        void adminMarksOrderDelivered() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED, OrderStatus.SHIPPED);

            OrderResponse result = service.updateStatus(order.getId(), OrderStatus.DELIVERED, "admin-1", ROLE_ADMIN);

            assertThat(result.status()).isEqualTo(OrderStatus.DELIVERED);
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_DELIVERED"), anyMap());
        }

        @Test
        void adminCancelThroughStatusRefundsLikeANormalCancel() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);
            order.setPaymentId("pay-1");

            service.updateStatus(order.getId(), OrderStatus.CANCELLED, "admin-1", ROLE_ADMIN);

            verify(paymentClient).refund(eq("pay-1"), anyString());
            verify(inventoryClient).returnToStock("res-1");
            verify(notificationClient).notify(eq(BUYER), eq("ORDER_CANCELLED"), anyMap());
            verify(notificationClient, never()).notify(anyString(), eq("ORDER_SHIPPED"), anyMap());
        }

        @Test
        void sellerCannotCancelTheWholeOrder() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);

            assertThatThrownBy(() -> service.updateStatus(order.getId(), OrderStatus.CANCELLED, SELLER, ROLE_SELLER))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        }

        /** CONFIRMED se obtine doar prin plata, nu prin PATCH. */
        @Test
        void orderCannotBeMarkedAsPaidByHand() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED);

            assertThatThrownBy(() -> service.updateStatus(order.getId(), OrderStatus.CONFIRMED, SELLER, ROLE_SELLER))
                    .isInstanceOf(InvalidOrderStateException.class);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.STOCK_RESERVED);
        }

        @Test
        void customerCannotChangeStatus() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);

            assertThatThrownBy(() -> service.updateStatus(order.getId(), OrderStatus.SHIPPED, BUYER, ROLE_CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void sellerWithoutProductsInOrderCannotChangeStatus() {
            Order order = existingOrder(BUYER, OrderStatus.STOCK_RESERVED, OrderStatus.CONFIRMED);

            assertThatThrownBy(() -> service.updateStatus(order.getId(), OrderStatus.SHIPPED, "seller-2", ROLE_SELLER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void invalidTransitionIsRefused() {
            Order order = existingOrder(BUYER);

            assertThatThrownBy(() -> service.updateStatus(order.getId(), OrderStatus.DELIVERED, "admin-1", ROLE_ADMIN))
                    .isInstanceOf(InvalidOrderStateException.class)
                    .hasMessageContaining("PENDING");
        }
    }
}
