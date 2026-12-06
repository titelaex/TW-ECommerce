package com.ecommerce.userservice.dto;

import com.ecommerce.userservice.domain.Address;

import java.util.UUID;

public record AddressResponse(
        UUID id,
        String recipientName,
        String city,
        String street,
        String postalCode,
        String phone,
        boolean defaultAddress
) {
    public static AddressResponse from(Address a) {
        return new AddressResponse(a.getId(), a.getRecipientName(), a.getCity(), a.getStreet(),
                a.getPostalCode(), a.getPhone(), a.isDefaultAddress());
    }
}
