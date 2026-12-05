package com.ecommerce.productservice.exception;

public class DuplicateSlugException extends RuntimeException {

    public DuplicateSlugException(String slug) {
        super("Exista deja o categorie cu slug '" + slug + "'");
    }
}