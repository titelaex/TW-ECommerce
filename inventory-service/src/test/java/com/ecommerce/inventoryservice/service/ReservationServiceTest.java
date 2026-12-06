package com.ecommerce.inventoryservice.service;

import com.ecommerce.inventoryservice.domain.InventoryItem;
import com.ecommerce.inventoryservice.domain.ReservationStatus;
import com.ecommerce.inventoryservice.domain.StockReservation;
import com.ecommerce.inventoryservice.dto.ReservationItemRequest;
import com.ecommerce.inventoryservice.dto.ReservationRequest;
import com.ecommerce.inventoryservice.dto.ReservationResponse;
import com.ecommerce.inventoryservice.exception.InsufficientStockException;
import com.ecommerce.inventoryservice.exception.InvalidStockException;
import com.ecommerce.inventoryservice.exception.ReservationNotFoundException;
import com.ecommerce.inventoryservice.repository.InventoryItemRepository;
import com.ecommerce.inventoryservice.repository.StockReservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private StockReservationRepository reservationRepository;

    @InjectMocks
    private ReservationService reservationService;

    @Test
    void reserveSucceedsAtomicallyAndAggregatesDuplicateProducts() {
        UUID orderId = UUID.randomUUID();
        UUID reservationId = UUID.randomUUID();
        InventoryItem prod1 = new InventoryItem("prod-1", "seller-1", 10);
        InventoryItem prod2 = new InventoryItem("prod-2", "seller-1", 5);

        when(reservationRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(inventoryItemRepository.findByProductIdInForUpdate(anyCollection())).thenReturn(List.of(prod1, prod2));
        when(reservationRepository.save(any(StockReservation.class))).thenAnswer(inv -> {
            StockReservation res = inv.getArgument(0);
            ReflectionTestUtils.setField(res, "id", reservationId);
            return res;
        });

        ReservationRequest request = new ReservationRequest(orderId, List.of(
                new ReservationItemRequest("prod-1", 2),
                new ReservationItemRequest("prod-1", 1),
                new ReservationItemRequest("prod-2", 4)
        ));

        ReservationResponse response = reservationService.reserve(request);

        assertEquals(reservationId.toString(), response.reservationId());
        assertEquals(3, prod1.getReservedQuantity());
        assertEquals(7, prod1.availableQuantity());
        assertEquals(4, prod2.getReservedQuantity());
        assertEquals(1, prod2.availableQuantity());
    }

    @Test
    void reserveIsIdempotentForExistingActiveReservation() {
        UUID orderId = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        StockReservation existing = new StockReservation(orderId);
        ReflectionTestUtils.setField(existing, "id", existingId);

        when(reservationRepository.findByOrderId(orderId)).thenReturn(Optional.of(existing));

        ReservationResponse response = reservationService.reserve(
                new ReservationRequest(orderId, List.of(new ReservationItemRequest("prod-1", 2))));

        assertEquals(existingId.toString(), response.reservationId());
        verify(inventoryItemRepository, never()).findByProductIdInForUpdate(anyCollection());
    }

    @Test
    void reserveRejectsWhenExistingReservationWasReleased() {
        UUID orderId = UUID.randomUUID();
        StockReservation released = new StockReservation(orderId);
        released.markReleased();

        when(reservationRepository.findByOrderId(orderId)).thenReturn(Optional.of(released));

        assertThrows(InvalidStockException.class, () -> reservationService.reserve(
                new ReservationRequest(orderId, List.of(new ReservationItemRequest("prod-1", 1)))));
    }

    @Test
    void reserveThrowsConflictAndModifiesNothingWhenAnyProductLacksStock() {
        UUID orderId = UUID.randomUUID();
        InventoryItem prod1 = new InventoryItem("prod-1", "seller-1", 10);
        InventoryItem prod2 = new InventoryItem("prod-2", "seller-1", 1);

        when(reservationRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(inventoryItemRepository.findByProductIdInForUpdate(anyCollection())).thenReturn(List.of(prod1, prod2));

        ReservationRequest request = new ReservationRequest(orderId, List.of(
                new ReservationItemRequest("prod-1", 2),
                new ReservationItemRequest("prod-2", 5)
        ));

        assertThrows(InsufficientStockException.class, () -> reservationService.reserve(request));
        assertEquals(0, prod1.getReservedQuantity());
        assertEquals(0, prod2.getReservedQuantity());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void confirmDecreasesStockAndReservedQuantity() {
        UUID reservationId = UUID.randomUUID();
        StockReservation reservation = new StockReservation(UUID.randomUUID());
        reservation.addLine("prod-1", 3);
        InventoryItem prod1 = new InventoryItem("prod-1", "seller-1", 10);
        prod1.reserve(3);

        when(reservationRepository.findById(reservationId)).thenReturn(Optional.of(reservation));
        when(inventoryItemRepository.findByProductIdInForUpdate(anyCollection())).thenReturn(List.of(prod1));

        reservationService.confirm(reservationId);

        assertEquals(ReservationStatus.CONFIRMED, reservation.getStatus());
        assertEquals(7, prod1.getStockQuantity());
        assertEquals(0, prod1.getReservedQuantity());
        assertEquals(7, prod1.availableQuantity());
    }

    @Test
    void confirmIsIdempotentAndRejectsReleasedReservation() {
        UUID confirmedId = UUID.randomUUID();
        StockReservation confirmed = new StockReservation(UUID.randomUUID());
        confirmed.markConfirmed();
        when(reservationRepository.findById(confirmedId)).thenReturn(Optional.of(confirmed));

        reservationService.confirm(confirmedId);
        verify(inventoryItemRepository, never()).findByProductIdInForUpdate(anyCollection());

        UUID releasedId = UUID.randomUUID();
        StockReservation released = new StockReservation(UUID.randomUUID());
        released.markReleased();
        when(reservationRepository.findById(releasedId)).thenReturn(Optional.of(released));

        assertThrows(InvalidStockException.class, () -> reservationService.confirm(releasedId));
    }

    @Test
    void releaseRestoresAvailableQuantityAndIsIdempotent() {
        UUID reservationId = UUID.randomUUID();
        StockReservation reservation = new StockReservation(UUID.randomUUID());
        reservation.addLine("prod-1", 4);
        InventoryItem prod1 = new InventoryItem("prod-1", "seller-1", 10);
        prod1.reserve(4);

        when(reservationRepository.findById(reservationId)).thenReturn(Optional.of(reservation));
        when(inventoryItemRepository.findByProductIdInForUpdate(anyCollection())).thenReturn(List.of(prod1));

        reservationService.release(reservationId);

        assertEquals(ReservationStatus.RELEASED, reservation.getStatus());
        assertEquals(10, prod1.getStockQuantity());
        assertEquals(0, prod1.getReservedQuantity());
        assertEquals(10, prod1.availableQuantity());

        // Al doilea apel este idempotent
        reservationService.release(reservationId);
        assertEquals(0, prod1.getReservedQuantity());
    }

    /** Comanda platita si apoi anulata: produsele vandute revin in stoc, o singura data. */
    @Test
    void returnPutsSoldProductsBackInStockOnlyOnce() {
        UUID reservationId = UUID.randomUUID();
        StockReservation reservation = new StockReservation(UUID.randomUUID());
        reservation.addLine("prod-1", 3);
        InventoryItem prod1 = new InventoryItem("prod-1", "seller-1", 10);
        prod1.reserve(3);
        when(reservationRepository.findById(reservationId)).thenReturn(Optional.of(reservation));
        when(inventoryItemRepository.findByProductIdInForUpdate(anyCollection())).thenReturn(List.of(prod1));
        reservationService.confirm(reservationId);
        assertEquals(7, prod1.getStockQuantity());

        reservationService.returnToStock(reservationId);
        reservationService.returnToStock(reservationId);

        assertEquals(ReservationStatus.RELEASED, reservation.getStatus());
        assertEquals(10, prod1.getStockQuantity());
        assertEquals(10, prod1.availableQuantity());
    }

    /** Daca vanzarea nu a apucat sa fie confirmata, produsele sunt doar rezervate: se elibereaza, nu se adauga. */
    @Test
    void returnOfUnconfirmedReservationOnlyReleasesIt() {
        UUID reservationId = UUID.randomUUID();
        StockReservation reservation = new StockReservation(UUID.randomUUID());
        reservation.addLine("prod-1", 3);
        InventoryItem prod1 = new InventoryItem("prod-1", "seller-1", 10);
        prod1.reserve(3);
        when(reservationRepository.findById(reservationId)).thenReturn(Optional.of(reservation));
        when(inventoryItemRepository.findByProductIdInForUpdate(anyCollection())).thenReturn(List.of(prod1));

        reservationService.returnToStock(reservationId);

        assertEquals(ReservationStatus.RELEASED, reservation.getStatus());
        assertEquals(10, prod1.getStockQuantity());
        assertEquals(0, prod1.getReservedQuantity());
    }

    @Test
    void releaseRejectsConfirmedOrMissingReservation() {
        UUID confirmedId = UUID.randomUUID();
        StockReservation confirmed = new StockReservation(UUID.randomUUID());
        confirmed.markConfirmed();
        when(reservationRepository.findById(confirmedId)).thenReturn(Optional.of(confirmed));

        assertThrows(InvalidStockException.class, () -> reservationService.release(confirmedId));

        UUID missingId = UUID.randomUUID();
        when(reservationRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThrows(ReservationNotFoundException.class, () -> reservationService.release(missingId));
    }
}