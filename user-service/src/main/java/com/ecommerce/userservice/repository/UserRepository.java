package com.ecommerce.userservice.repository;

import com.ecommerce.userservice.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, String> {
}
