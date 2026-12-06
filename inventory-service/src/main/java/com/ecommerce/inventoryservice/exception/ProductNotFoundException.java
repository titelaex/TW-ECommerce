package com.ecommerce.inventoryservice.exception;

public class ProductNotFoundException extends RuntimeException {
    public ProductNotFoundException(String productId) {
        super("Produsul " + productId + " nu exista");
    }
}
