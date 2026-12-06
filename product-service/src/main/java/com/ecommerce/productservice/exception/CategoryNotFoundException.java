package com.ecommerce.productservice.exception;

import java.util.UUID;

public class CategoryNotFoundException extends RuntimeException {

    public CategoryNotFoundException(UUID id) {
        super("Categoria " + id + " nu exista");
    }

    public CategoryNotFoundException(String slug) {
        super("Categoria cu slug '" + slug + "' nu exista");
    }
}