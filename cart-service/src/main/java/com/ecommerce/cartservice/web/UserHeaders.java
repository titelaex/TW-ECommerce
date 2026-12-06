package com.ecommerce.cartservice.web;

/**
 * Header-ul pus de api-gateway dupa validarea token-ului Firebase.
 * Serviciul nu e expus direct, deci are incredere in aceasta valoare.
 */
public final class UserHeaders {

    public static final String USER_ID = "X-User-Id";

    private UserHeaders() {
    }
}
