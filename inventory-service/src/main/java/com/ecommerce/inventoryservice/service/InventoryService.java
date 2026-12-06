package com.ecommerce.inventoryservice.service;

import com.ecommerce.inventoryservice.client.ProductClient;
import com.ecommerce.inventoryservice.domain.InventoryItem;
import com.ecommerce.inventoryservice.dto.InventoryResponse;
import com.ecommerce.inventoryservice.exception.ForbiddenException;
import com.ecommerce.inventoryservice.exception.InvalidStockException;
import com.ecommerce.inventoryservice.exception.InventoryNotFoundException;
import com.ecommerce.inventoryservice.exception.ProductNotFoundException;
import com.ecommerce.inventoryservice.repository.InventoryItemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.ecommerce.inventoryservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.inventoryservice.web.UserHeaders.ROLE_SELLER;

@Service
public class InventoryService {

    private final InventoryItemRepository inventoryItemRepository;
    private final ProductClient productClient;

    public InventoryService(InventoryItemRepository inventoryItemRepository, ProductClient productClient) {
        this.inventoryItemRepository = inventoryItemRepository;
        this.productClient = productClient;
    }

    @Transactional(readOnly = true)
    public InventoryResponse getStock(String productId) {
        InventoryItem item = inventoryItemRepository.findByProductId(productId)
                .orElseThrow(() -> new InventoryNotFoundException(productId));
        return InventoryResponse.from(item);
    }

    @Transactional
    public InventoryResponse upsertStock(String productId, int stockQuantity, String userId, String role) {
        if (!ROLE_SELLER.equals(role) && !ROLE_ADMIN.equals(role)) {
            throw new ForbiddenException("Doar vanzatorii sau administratorii pot actualiza stocul");
        }

        // Proprietarul vine din product-service, nu din cine apeleaza primul.
        String sellerId = productClient.findSellerId(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
        if (!sellerId.equals(userId) && !ROLE_ADMIN.equals(role)) {
            throw new ForbiddenException("Poti actualiza stocul doar pentru propriile produse");
        }

        InventoryItem item = inventoryItemRepository.findByProductIdForUpdate(productId)
                .orElse(null);

        if (item == null) {
            InventoryItem created = new InventoryItem(productId, sellerId, stockQuantity);
            return InventoryResponse.from(inventoryItemRepository.save(created));
        }


        if (stockQuantity < item.getReservedQuantity()) {
            throw new InvalidStockException(
                    "Stocul nu poate fi mai mic decat cantitatea deja rezervata (" + item.getReservedQuantity() + ")");
        }

        item.assignSeller(sellerId);
        item.updateStock(stockQuantity);
        return InventoryResponse.from(inventoryItemRepository.save(item));
    }
}