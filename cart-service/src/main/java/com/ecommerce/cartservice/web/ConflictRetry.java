package com.ecommerce.cartservice.web;

import org.springframework.dao.DataIntegrityViolationException;

import java.util.function.Supplier;

/**
 * Doua cereri simultane ale aceluiasi utilizator pot incerca sa creeze acelasi rand; a doua incalca
 * constrangerea de unicitate. Reluata intr-o tranzactie noua, gaseste randul deja creat.
 */
final class ConflictRetry {

    private static final int MAX_ATTEMPTS = 3;

    private ConflictRetry() {
    }

    static <T> T run(Supplier<T> action) {
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (DataIntegrityViolationException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw e;
                }
            }
        }
    }
}
