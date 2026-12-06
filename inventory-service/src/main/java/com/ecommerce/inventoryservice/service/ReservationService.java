package com.ecommerce.inventoryservice.service;

import com.ecommerce.inventoryservice.domain.InventoryItem;
import com.ecommerce.inventoryservice.domain.ReservationLine;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ReservationService {

    private final InventoryItemRepository inventoryItemRepository;
    private final StockReservationRepository reservationRepository;

    public ReservationService(InventoryItemRepository inventoryItemRepository,
                              StockReservationRepository reservationRepository) {
        this.inventoryItemRepository = inventoryItemRepository;
        this.reservationRepository = reservationRepository;
    }

    @Transactional
    public ReservationResponse reserve(ReservationRequest request) {
        StockReservation existing = reservationRepository.findByOrderId(request.orderId()).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == ReservationStatus.RELEASED) {
                throw new InvalidStockException("Rezervarea pentru comanda " + request.orderId() + " a fost deja eliberata");
            }
            return new ReservationResponse(existing.getId().toString());
        }

        // Agregam cantitatile pe productId si pastram ordinea sortata pentru a evita deadlock-uri
        Map<String, Integer> requestedByProduct = new TreeMap<>();
        for (ReservationItemRequest item : request.items()) {
            requestedByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        Map<String, InventoryItem> lockedItems = lockItems(requestedByProduct.keySet());

        // Verificam toate produsele inainte de a modifica stocul (atomicitate)
        for (Map.Entry<String, Integer> entry : requestedByProduct.entrySet()) {
            String productId = entry.getKey();
            int qty = entry.getValue();
            InventoryItem item = lockedItems.get(productId);
            if (item == null || !item.canReserve(qty)) {
                int available = item == null ? 0 : item.availableQuantity();
                throw new InsufficientStockException(
                        "Stoc insuficient pentru produsul " + productId + " (disponibil: " + available + ", cerut: " + qty + ")");
            }
        }

        StockReservation reservation = new StockReservation(request.orderId());
        for (Map.Entry<String, Integer> entry : requestedByProduct.entrySet()) {
            InventoryItem item = lockedItems.get(entry.getKey());
            item.reserve(entry.getValue());
            reservation.addLine(entry.getKey(), entry.getValue());
        }

        inventoryItemRepository.saveAll(lockedItems.values());
        StockReservation saved = reservationRepository.save(reservation);
        return new ReservationResponse(saved.getId().toString());
    }

    @Transactional
    public void confirm(UUID reservationId) {
        StockReservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));

        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            return;
        }
        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            throw new InvalidStockException("Rezervarea " + reservationId + " a fost deja eliberata");
        }

        List<String> productIds = reservation.getLines().stream()
                .map(ReservationLine::getProductId)
                .sorted()
                .toList();
        Map<String, InventoryItem> lockedItems = lockItems(productIds);

        for (ReservationLine line : reservation.getLines()) {
            InventoryItem item = lockedItems.get(line.getProductId());
            if (item != null) {
                item.confirm(line.getQuantity());
            }
        }

        reservation.markConfirmed();
        inventoryItemRepository.saveAll(lockedItems.values());
        reservationRepository.save(reservation);
    }

    @Transactional
    public void release(UUID reservationId) {
        StockReservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));

        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            return;
        }
        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            throw new InvalidStockException("Rezervarea " + reservationId + " este deja confirmata");
        }

        List<String> productIds = reservation.getLines().stream()
                .map(ReservationLine::getProductId)
                .sorted()
                .toList();
        Map<String, InventoryItem> lockedItems = lockItems(productIds);

        for (ReservationLine line : reservation.getLines()) {
            InventoryItem item = lockedItems.get(line.getProductId());
            if (item != null) {
                item.release(line.getQuantity());
            }
        }

        reservation.markReleased();
        inventoryItemRepository.saveAll(lockedItems.values());
        reservationRepository.save(reservation);
    }

    /** Comanda platita a fost anulata: produsele vandute revin in stoc. Idempotent. */
    @Transactional
    public void returnToStock(UUID reservationId) {
        StockReservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
        if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
            // RESERVED: confirmarea nu a mai ajuns aici, deci doar eliberam rezervarea. RELEASED: nimic de facut.
            release(reservationId);
            return;
        }

        List<String> productIds = reservation.getLines().stream()
                .map(ReservationLine::getProductId)
                .sorted()
                .toList();
        Map<String, InventoryItem> lockedItems = lockItems(productIds);
        for (ReservationLine line : reservation.getLines()) {
            InventoryItem item = lockedItems.get(line.getProductId());
            if (item != null) {
                item.returnSold(line.getQuantity());
            }
        }
        reservation.markReleased();
        inventoryItemRepository.saveAll(lockedItems.values());
        reservationRepository.save(reservation);
    }

    private Map<String, InventoryItem> lockItems(java.util.Collection<String> productIds) {
        return inventoryItemRepository.findByProductIdInForUpdate(productIds).stream()
                .collect(Collectors.toMap(InventoryItem::getProductId, Function.identity()));
    }
}