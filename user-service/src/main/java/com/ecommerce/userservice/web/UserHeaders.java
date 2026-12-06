package com.ecommerce.userservice.web;

/**
 * Header-ele puse de api-gateway dupa validarea token-ului Firebase.
 * Serviciul nu e expus direct, deci are incredere in aceste valori.
 */
public final class UserHeaders {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_EMAIL = "X-User-Email";
    public static final String USER_ROLE = "X-User-Role";

    private UserHeaders() {
    }
}
