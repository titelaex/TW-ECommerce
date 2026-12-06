package com.ecommerce.inventoryservice.repository;

import com.ecommerce.inventoryservice.domain.StockReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

    /** Cu lock: doua confirmari / eliberari simultane ale aceleiasi rezervari nu modifica stocul de doua ori. */
    @Override
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockReservation> findById(UUID id);

    Optional<StockReservation> findByOrderId(UUID orderId);
}