package com.shoploc.store.store;

import java.math.BigDecimal;
import java.util.UUID;

public record StoreResponse(UUID id, UUID ownerId, String name, String description, String address,
                            BigDecimal latitude, BigDecimal longitude, int pickupExpiryDelayMin,
                            StoreStatus status, int version) {

    static StoreResponse from(Store store) {
        return new StoreResponse(store.getId(), store.getOwnerId(), store.getName(), store.getDescription(),
                store.getAddress(), store.getLatitude(), store.getLongitude(), store.getPickupExpiryDelayMin(),
                store.getStatus(), store.getVersion());
    }
}
