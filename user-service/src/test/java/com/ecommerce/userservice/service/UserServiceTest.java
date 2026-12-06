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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private FirebaseAuth firebaseAuth;

    @InjectMocks
    private UserService userService;

    @Test
    void getMeCreatesCustomerProfileOnFirstCall() {
        when(userRepository.findById("uid-1")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = userService.getMe("uid-1", "ana@test.ro", "CUSTOMER");

        assertEquals("uid-1", response.id());
        assertEquals("ana@test.ro", response.email());
        assertEquals(Role.CUSTOMER, response.role());
        assertEquals(SellerStatus.NONE, response.sellerStatus());
    }

    @Test
    void getMeReturnsExistingProfileWithoutSaving() {
        User existing = new User("uid-1", "ana@test.ro", Role.SELLER);
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(existing));

        UserResponse response = userService.getMe("uid-1", "ana@test.ro", "CUSTOMER");

        assertEquals(Role.SELLER, response.role());
        verify(userRepository, never()).save(any());
    }

    @Test
    void updateMeChangesNameAndPhone() {
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(new User("uid-1", "ana@test.ro", Role.CUSTOMER)));

        UserResponse response = userService.updateMe("uid-1", "ana@test.ro", "CUSTOMER",
                new UpdateProfileRequest("  Ana Pop ", "0712345678"));

        assertEquals("Ana Pop", response.name());
        assertEquals("0712345678", response.phone());
    }

    @Test
    void sellerRequestMarksCustomerAsPending() {
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(new User("uid-1", "ana@test.ro", Role.CUSTOMER)));

        UserResponse response = userService.requestSeller("uid-1", "ana@test.ro", "CUSTOMER");

        assertEquals(SellerStatus.PENDING, response.sellerStatus());
        assertEquals(Role.CUSTOMER, response.role());
    }

    @Test
    void sellerRequestRejectedWhenAlreadyPending() {
        User user = new User("uid-1", "ana@test.ro", Role.CUSTOMER);
        user.setSellerStatus(SellerStatus.PENDING);
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(user));

        assertThrows(ConflictException.class, () -> userService.requestSeller("uid-1", null, "CUSTOMER"));
    }

    @Test
    void sellerRequestRejectedForSeller() {
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(new User("uid-1", "ana@test.ro", Role.SELLER)));

        assertThrows(ConflictException.class, () -> userService.requestSeller("uid-1", null, "SELLER"));
    }

    @Test
    void adminApprovesSellerAndSetsFirebaseClaim() throws Exception {
        User user = new User("uid-1", "ana@test.ro", Role.CUSTOMER);
        user.setSellerStatus(SellerStatus.PENDING);
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(user));

        UserResponse response = userService.changeRole("uid-1", Role.SELLER, "ADMIN");

        assertEquals(Role.SELLER, response.role());
        assertEquals(SellerStatus.APPROVED, response.sellerStatus());
        verify(firebaseAuth).setCustomUserClaims("uid-1", Map.of("role", "SELLER"));
    }

    /** In mod dev (fara cheia Firebase) rolul se salveaza doar in users_db. */
    @Test
    void changeRoleWorksWithoutFirebaseInDevMode() {
        when(userRepository.findById("uid-1")).thenReturn(Optional.of(new User("uid-1", null, Role.CUSTOMER)));

        UserResponse response = new UserService(userRepository, null).changeRole("uid-1", Role.SELLER, "ADMIN");

        assertEquals(Role.SELLER, response.role());
    }

    @Test
    void changeRoleRejectedForNonAdmin() {
        assertThrows(ForbiddenException.class, () -> userService.changeRole("uid-1", Role.ADMIN, "SELLER"));
        verifyNoInteractions(userRepository, firebaseAuth);
    }

    @Test
    void changeRoleFailsForUnknownUser() {
        when(userRepository.findById("nobody")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> userService.changeRole("nobody", Role.SELLER, "ADMIN"));
        verifyNoInteractions(firebaseAuth);
    }
}
