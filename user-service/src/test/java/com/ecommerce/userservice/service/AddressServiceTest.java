package com.ecommerce.userservice.service;

import com.ecommerce.userservice.domain.Address;
import com.ecommerce.userservice.dto.AddressRequest;
import com.ecommerce.userservice.dto.AddressResponse;
import com.ecommerce.userservice.exception.NotFoundException;
import com.ecommerce.userservice.repository.AddressRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    @Mock
    private AddressRepository addressRepository;

    @InjectMocks
    private AddressService addressService;

    private static AddressRequest request(boolean makeDefault) {
        return new AddressRequest("Ana Pop", "Cluj-Napoca", "Cluj", "Str. Memorandumului 1", "400114", "0712345678", makeDefault);
    }

    private static Address existing(boolean isDefault) {
        Address a = new Address("uid-1");
        a.setDefaultAddress(isDefault);
        return a;
    }

    @Test
    void firstAddressBecomesDefault() {
        when(addressRepository.existsByUserId("uid-1")).thenReturn(false);
        when(addressRepository.save(any(Address.class))).thenAnswer(inv -> inv.getArgument(0));

        AddressResponse response = addressService.create("uid-1", request(false));

        assertTrue(response.defaultAddress());
        assertEquals("Cluj", response.county());
    }

    @Test
    void newDefaultAddressUnsetsPreviousDefault() {
        Address old = existing(true);
        when(addressRepository.findByUserIdOrderByCreatedAtAsc("uid-1")).thenReturn(List.of(old));
        when(addressRepository.save(any(Address.class))).thenAnswer(inv -> inv.getArgument(0));

        AddressResponse response = addressService.create("uid-1", request(true));

        assertTrue(response.defaultAddress());
        assertFalse(old.isDefaultAddress());
    }

    @Test
    void nonDefaultAddressKeepsExistingDefault() {
        when(addressRepository.existsByUserId("uid-1")).thenReturn(true);
        when(addressRepository.save(any(Address.class))).thenAnswer(inv -> inv.getArgument(0));

        AddressResponse response = addressService.create("uid-1", request(false));

        assertFalse(response.defaultAddress());
    }

    @Test
    void updateOfAnotherUsersAddressIsNotFound() {
        UUID id = UUID.randomUUID();
        when(addressRepository.findByIdAndUserId(id, "uid-2")).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> addressService.update("uid-2", id, request(false)));
    }

    @Test
    void deletingDefaultAddressPromotesAnotherOne() {
        UUID id = UUID.randomUUID();
        Address toDelete = existing(true);
        Address other = existing(false);
        when(addressRepository.findByIdAndUserId(id, "uid-1")).thenReturn(Optional.of(toDelete));
        when(addressRepository.findByUserIdOrderByCreatedAtAsc("uid-1")).thenReturn(List.of(other));

        addressService.delete("uid-1", id);

        verify(addressRepository).delete(toDelete);
        assertTrue(other.isDefaultAddress());
    }
}
