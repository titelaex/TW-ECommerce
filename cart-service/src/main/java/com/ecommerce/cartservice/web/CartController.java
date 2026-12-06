package com.ecommerce.cartservice.web;

import com.ecommerce.cartservice.dto.AddItemRequest;
import com.ecommerce.cartservice.dto.CartResponse;
import com.ecommerce.cartservice.dto.UpdateQuantityRequest;
import com.ecommerce.cartservice.service.CartService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponse get(@RequestHeader(UserHeaders.USER_ID) String userId) {
        return cartService.get(userId);
    }

    @PostMapping("/items")
    public CartResponse addItem(
            @RequestHeader(UserHeaders.USER_ID) String userId,
            @Valid @RequestBody AddItemRequest request) {
        return ConflictRetry.run(() -> cartService.addItem(userId, request));
    }

    @PatchMapping("/items/{productId}")
    public CartResponse updateQuantity(
            @RequestHeader(UserHeaders.USER_ID) String userId,
            @PathVariable UUID productId,
            @Valid @RequestBody UpdateQuantityRequest request) {
        return cartService.updateQuantity(userId, productId, request.quantity());
    }

    @DeleteMapping("/items/{productId}")
    public CartResponse removeItem(@RequestHeader(UserHeaders.USER_ID) String userId, @PathVariable UUID productId) {
        return cartService.removeItem(userId, productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@RequestHeader(UserHeaders.USER_ID) String userId) {
        cartService.clear(userId);
    }
}
