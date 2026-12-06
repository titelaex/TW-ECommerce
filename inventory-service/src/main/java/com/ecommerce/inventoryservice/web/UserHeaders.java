package com.ecommerce.inventoryservice.web;

public final class UserHeaders {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLE = "X-User-Role";

    public static final String ROLE_CUSTOMER = "CUSTOMER";
    public static final String ROLE_SELLER = "SELLER";
    public static final String ROLE_ADMIN = "ADMIN";

    private UserHeaders() {
    }
}