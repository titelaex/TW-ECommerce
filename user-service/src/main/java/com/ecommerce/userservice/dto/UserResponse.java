package com.ecommerce.userservice.dto;

import com.ecommerce.userservice.domain.Role;
import com.ecommerce.userservice.domain.SellerStatus;
import com.ecommerce.userservice.domain.User;

import java.time.Instant;

public record UserResponse(
        String id,
        String email,
        String name,
        String phone,
        Role role,
        SellerStatus sellerStatus,
        Instant createdAt
) {
    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getName(), u.getPhone(),
                u.getRole(), u.getSellerStatus(), u.getCreatedAt());
    }
}
