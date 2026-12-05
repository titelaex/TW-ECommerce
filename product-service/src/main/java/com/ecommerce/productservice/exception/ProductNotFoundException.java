package com.ecommerce.productservice.exception;

import java.util.UUID;

public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(UUID id) {
        super("Produsul " + id + " nu exista");
    }
}