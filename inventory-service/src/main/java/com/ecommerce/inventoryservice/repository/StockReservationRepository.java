package com.ecommerce.inventoryservice.repository;

import com.ecommerce.inventoryservice.domain.StockReservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

    Optional<StockReservation> findByOrderId(UUID orderId);
}