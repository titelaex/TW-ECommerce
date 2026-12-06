package com.ecommerce.userservice.service;

import com.ecommerce.userservice.domain.Role;
import com.ecommerce.userservice.domain.SellerStatus;
import com.ecommerce.userservice.domain.User;
import com.ecommerce.userservice.dto.UpdateProfileRequest;
import com.ecommerce.userservice.dto.UserResponse;
import com.ecommerce.userservice.exception.ConflictException;
import com.ecommerce.userservice.exception.ForbiddenException;
import com.ecommerce.userservice.exception.NotFoundException;
import com.ecommerce.userservice.repository.UserRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    /** null in modul dev (firebase.dev-mode=true), cand nu exista cheia Firebase. */
    private final FirebaseAuth firebaseAuth;

    public UserService(UserRepository userRepository, @Nullable FirebaseAuth firebaseAuth) {
        this.userRepository = userRepository;
        this.firebaseAuth = firebaseAuth;
    }

    /** Profilul utilizatorului logat; il creeaza la primul apel (upsert dupa Firebase UID). */
    @Transactional
    public UserResponse getMe(String userId, String email, String tokenRole) {
        return UserResponse.from(getOrCreate(userId, email, tokenRole));
    }

    @Transactional
    public UserResponse updateMe(String userId, String email, String tokenRole, UpdateProfileRequest request) {
        User user = getOrCreate(userId, email, tokenRole);
        user.setName(request.name().trim());
        user.setPhone(request.phone());
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse requestSeller(String userId, String email, String tokenRole) {
        User user = getOrCreate(userId, email, tokenRole);
        if (user.getRole() != Role.CUSTOMER) {
            throw new ConflictException("Doar un client poate cere sa devina vanzator");
        }
        if (user.getSellerStatus() == SellerStatus.PENDING) {
            throw new ConflictException("Cererea de vanzator este deja in asteptare");
        }
        user.setSellerStatus(SellerStatus.PENDING);
        return UserResponse.from(user);
    }

    /**
     * Doar ADMIN. Salveaza rolul in users_db si il pune ca custom claim in Firebase;
     * utilizatorul vede noul rol dupa ce isi reinnoieste token-ul.
     */
    @Transactional
    public UserResponse changeRole(String targetUserId, Role newRole, String callerRole) {
        if (!Role.ADMIN.name().equals(callerRole)) {
            throw new ForbiddenException("Doar administratorii pot schimba rolul");
        }
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new NotFoundException("Utilizatorul " + targetUserId + " nu exista"));

        user.setRole(newRole);
        if (newRole == Role.SELLER) {
            user.setSellerStatus(SellerStatus.APPROVED);
        } else if (newRole == Role.CUSTOMER) {
            user.setSellerStatus(SellerStatus.NONE);
        }

        if (firebaseAuth == null) {
            log.warn("Mod dev: rolul {} pentru {} e salvat doar in users_db, nu si in Firebase", newRole, targetUserId);
            return UserResponse.from(user);
        }
        try {
            firebaseAuth.setCustomUserClaims(targetUserId, Map.of("role", newRole.name()));
        } catch (FirebaseAuthException e) {
            // exceptia anuleaza tranzactia, deci users_db ramane in sincron cu Firebase
            throw new IllegalStateException("Nu am putut seta rolul in Firebase: " + e.getMessage(), e);
        }
        return UserResponse.from(user);
    }

    private User getOrCreate(String userId, String email, String tokenRole) {
        User user = userRepository.findById(userId)
                .orElseGet(() -> userRepository.save(new User(userId, email, parseRole(tokenRole))));
        if (email != null && !Objects.equals(email, user.getEmail())) {
            user.setEmail(email);
        }
        return user;
    }

    private static Role parseRole(String role) {
        try {
            return role == null ? Role.CUSTOMER : Role.valueOf(role);
        } catch (IllegalArgumentException e) {
            return Role.CUSTOMER;
        }
    }
}
