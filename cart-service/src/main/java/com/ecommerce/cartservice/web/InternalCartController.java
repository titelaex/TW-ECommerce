package com.ecommerce.cartservice.web;

import com.ecommerce.cartservice.dto.InternalCartResponse;
import com.ecommerce.cartservice.service.CartService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Apelat doar de order-service (checkout / dupa plata); api-gateway nu expune /internal/**. */
@RestController
@RequestMapping("/internal/carts")
public class InternalCartController {

    private final CartService cartService;

    public InternalCartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping("/{userId}")
    public InternalCartResponse get(@PathVariable String userId) {
        return InternalCartResponse.from(cartService.get(userId));
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable String userId) {
        cartService.clear(userId);
    }
}
