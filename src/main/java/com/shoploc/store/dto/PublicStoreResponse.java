package com.shoploc.store.dto;

import java.math.BigDecimal;
import java.util.UUID;
import com.shoploc.store.entity.Store;

/** Public page of a store: no owner, status or version. */
public record PublicStoreResponse(UUID id, String name, String description, String address,
                                  BigDecimal latitude, BigDecimal longitude, int pickupExpiryDelayMin) {

    public static PublicStoreResponse from(Store store) {
        return new PublicStoreResponse(store.getId(), store.getName(), store.getDescription(), store.getAddress(),
                store.getLatitude(), store.getLongitude(), store.getPickupExpiryDelayMin());
    }
}
