package com.ecommerce.userservice.web;

import com.ecommerce.userservice.dto.ChangeRoleRequest;
import com.ecommerce.userservice.dto.UpdateProfileRequest;
import com.ecommerce.userservice.dto.UserResponse;
import com.ecommerce.userservice.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public UserResponse getMe(
            @RequestHeader(UserHeaders.USER_ID) String userId,
            @RequestHeader(value = UserHeaders.USER_EMAIL, required = false) String email,
            @RequestHeader(value = UserHeaders.USER_ROLE, required = false) String role) {
        return ConflictRetry.run(() -> userService.getMe(userId, email, role));
    }

    @PutMapping("/me")
    public UserResponse updateMe(
            @RequestHeader(UserHeaders.USER_ID) String userId,
            @RequestHeader(value = UserHeaders.USER_EMAIL, required = false) String email,
            @RequestHeader(value = UserHeaders.USER_ROLE, required = false) String role,
            @Valid @RequestBody UpdateProfileRequest request) {
        return ConflictRetry.run(() -> userService.updateMe(userId, email, role, request));
    }

    @PostMapping("/me/seller-request")
    public UserResponse requestSeller(
            @RequestHeader(UserHeaders.USER_ID) String userId,
            @RequestHeader(value = UserHeaders.USER_EMAIL, required = false) String email,
            @RequestHeader(value = UserHeaders.USER_ROLE, required = false) String role) {
        return ConflictRetry.run(() -> userService.requestSeller(userId, email, role));
    }

    @PatchMapping("/{id}/role")
    public UserResponse changeRole(
            @PathVariable String id,
            @RequestHeader(UserHeaders.USER_ROLE) String role,
            @Valid @RequestBody ChangeRoleRequest request) {
        return userService.changeRole(id, request.role(), role);
    }
}
