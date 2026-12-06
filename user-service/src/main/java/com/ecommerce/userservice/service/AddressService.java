package com.ecommerce.userservice.service;

import com.ecommerce.userservice.domain.Address;
import com.ecommerce.userservice.dto.AddressRequest;
import com.ecommerce.userservice.dto.AddressResponse;
import com.ecommerce.userservice.exception.NotFoundException;
import com.ecommerce.userservice.repository.AddressRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Adresele de livrare. Regula: fiecare utilizator are cel mult o adresa implicita. */
@Service
public class AddressService {

    private final AddressRepository addressRepository;

    public AddressService(AddressRepository addressRepository) {
        this.addressRepository = addressRepository;
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> list(String userId) {
        return addressRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(AddressResponse::from)
                .toList();
    }

    @Transactional
    public AddressResponse create(String userId, AddressRequest request) {
        // prima adresa devine automat implicita
        boolean makeDefault = request.defaultAddress() || !addressRepository.existsByUserId(userId);
        if (makeDefault) {
            clearDefault(userId);
        }
        Address address = new Address(userId);
        apply(address, request);
        address.setDefaultAddress(makeDefault);
        return AddressResponse.from(addressRepository.save(address));
    }

    @Transactional
    public AddressResponse update(String userId, UUID id, AddressRequest request) {
        Address address = find(userId, id);
        // adresa implicita nu se poate "dezactiva" direct, doar alegand alta adresa ca implicita
        if (request.defaultAddress() && !address.isDefaultAddress()) {
            clearDefault(userId);
            address.setDefaultAddress(true);
        }
        apply(address, request);
        return AddressResponse.from(address);
    }

    @Transactional
    public void delete(String userId, UUID id) {
        Address address = find(userId, id);
        addressRepository.delete(address);
        if (address.isDefaultAddress()) {
            addressRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                    .filter(a -> !id.equals(a.getId()))
                    .findFirst()
                    .ifPresent(a -> a.setDefaultAddress(true));
        }
    }

    private Address find(String userId, UUID id) {
        // cautam dupa id SI userId, ca nimeni sa nu poata modifica adresa altcuiva
        return addressRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new NotFoundException("Adresa " + id + " nu exista"));
    }

    private void clearDefault(String userId) {
        addressRepository.findByUserIdOrderByCreatedAtAsc(userId)
                .forEach(a -> a.setDefaultAddress(false));
    }

    private static void apply(Address address, AddressRequest request) {
        address.setRecipientName(request.recipientName().trim());
        address.setCity(request.city().trim());
        address.setCounty(request.county().trim());
        address.setStreet(request.street().trim());
        address.setPostalCode(request.postalCode());
        address.setPhone(request.phone());
    }
}
