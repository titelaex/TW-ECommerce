package com.ecommerce.orderservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Produsele nu vin de la client: order-service le citeste din cart-service,
 * ca preturile sa nu poata fi manipulate din frontend.
 */
public record CheckoutRequest(@NotNull @Valid AddressDto shippingAddress) {

    public record AddressDto(
            @NotBlank @Size(max = 255) String fullName,
            @NotBlank @Size(max = 255) String phone,
            @NotBlank @Size(max = 255) String street,
            @NotBlank @Size(max = 255) String city,
            @NotBlank @Size(max = 255) String county,
            @NotBlank @Size(max = 255) String postalCode) {
    }
}
