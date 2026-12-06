package com.ecommerce.userservice.repository;

import com.ecommerce.userservice.domain.Address;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AddressRepository extends JpaRepository<Address, UUID> {

    List<Address> findByUserIdOrderByCreatedAtAsc(String userId);

    Optional<Address> findByIdAndUserId(UUID id, String userId);

    boolean existsByUserId(String userId);
}
