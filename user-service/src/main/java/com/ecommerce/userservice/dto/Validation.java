package com.ecommerce.userservice.dto;

/** Formatele acceptate pentru telefon si cod postal (Romania). */
final class Validation {

    static final String PHONE = "^(\\+40|0)7\\d{8}$";
    static final String PHONE_MESSAGE = "telefon invalid, ex. 0712345678 sau +40712345678";
    static final String POSTAL_CODE = "^\\d{6}$";
    static final String POSTAL_CODE_MESSAGE = "codul postal are 6 cifre";

    private Validation() {
    }
}
