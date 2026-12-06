package com.ecommerce.inventoryservice.exception;

public class InventoryNotFoundException extends RuntimeException {

    public InventoryNotFoundException(String productId) {
        super("Nu exista stoc inregistrat pentru produsul " + productId);
    }
}