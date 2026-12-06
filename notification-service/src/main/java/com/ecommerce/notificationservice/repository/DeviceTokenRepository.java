package com.ecommerce.notificationservice.repository;

import com.ecommerce.notificationservice.domain.DeviceToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, String> {

    List<DeviceToken> findByUserId(String userId);
}
