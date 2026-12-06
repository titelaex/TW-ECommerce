package com.ecommerce.orderservice.exception;

import java.util.List;

/** Produse din cos care au fost sterse de vanzator intre timp (-> 409). */
public class ProductUnavailableException extends RuntimeException {
    public ProductUnavailableException(List<String> productNames) {
        super("Produse care nu mai sunt disponibile: " + String.join(", ", productNames) + ". Scoate-le din cos.");
    }
}
