package com.ecommerce.cartservice.repository;

import com.ecommerce.cartservice.domain.Cart;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** cart_items se salveaza/sterg prin cascade din Cart, deci nu au repository separat. */
public interface CartRepository extends JpaRepository<Cart, UUID> {

    Optional<Cart> findByUserId(String userId);
}
