package com.ecommerce.userservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AddressRequest(
        @NotBlank @Size(max = 100) String recipientName,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 100) String county,
        @NotBlank @Size(max = 200) String street,
        @NotNull @Pattern(regexp = Validation.POSTAL_CODE, message = Validation.POSTAL_CODE_MESSAGE) String postalCode,
        @NotNull @Pattern(regexp = Validation.PHONE, message = Validation.PHONE_MESSAGE) String phone,
        boolean defaultAddress
) {
}
