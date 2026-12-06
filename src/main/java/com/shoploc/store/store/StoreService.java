package com.shoploc.store.store;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.shoploc.store.exception.StoreAlreadyExistsException;
import com.shoploc.store.exception.StoreNotFoundException;
import com.shoploc.store.security.StoreOwnershipChecker;

@Service
public class StoreService {

    /** Proposed value, to be confirmed by the PO. */
    static final int DEFAULT_PICKUP_EXPIRY_DELAY_MIN = 60;

    private static final int COORDINATE_SCALE = 6;
    private static final String ONE_STORE_PER_OWNER = "store_owner_unique";

    private final StoreRepository stores;
    private final StoreOwnershipChecker ownership;

    public StoreService(StoreRepository stores, StoreOwnershipChecker ownership) {
        this.stores = stores;
        this.ownership = ownership;
    }

    /** Creates the store of a merchant; it is visible at once since the account was validated by the association. */
    @Transactional
    public StoreResponse create(UUID ownerId, CreateStoreRequest request) {
        if (stores.existsByOwnerId(ownerId)) {
            throw new StoreAlreadyExistsException();
        }
        int pickupDelay = request.pickupExpiryDelayMin() == null
                ? DEFAULT_PICKUP_EXPIRY_DELAY_MIN
                : request.pickupExpiryDelayMin();
        Store store = new Store(ownerId, request.name(), request.address(), StoreStatus.ACTIVE, pickupDelay);
        applyProfile(store, request);
        try {
            return StoreResponse.from(stores.saveAndFlush(store));
        } catch (DataIntegrityViolationException e) {
            // Two requests of the same merchant at the same time: the database keeps the first store only
            if (violates(e, ONE_STORE_PER_OWNER)) {
                throw new StoreAlreadyExistsException();
            }
            throw e;
        }
    }

    /** The store of the merchant, whatever its status. */
    @Transactional(readOnly = true)
    public StoreResponse mine(UUID ownerId) {
        return stores.findByOwnerId(ownerId)
                .map(StoreResponse::from)
                .orElseThrow(() -> new StoreNotFoundException("This merchant has no store"));
    }

    /** Public page of a store; a disabled store is only visible to its owner ({@code callerId} may be null). */
    @Transactional(readOnly = true)
    public PublicStoreResponse publicProfile(UUID storeId, UUID callerId) {
        return stores.findById(storeId)
                .filter(store -> store.getStatus() == StoreStatus.ACTIVE || store.getOwnerId().equals(callerId))
                .map(PublicStoreResponse::from)
                .orElseThrow(() -> new StoreNotFoundException(storeId));
    }

    /**
     * Replaces the profile of a store owned by the caller. A stale version, or a change saved by
     * someone else in the meantime, throws OptimisticLockingFailureException and nothing is changed.
     * Every accepted update writes the row and increases the version, even if the profile is the same.
     */
    @Transactional
    public StoreResponse update(UUID storeId, Jwt jwt, UpdateStoreRequest request) {
        Store store = ownership.requireOwnedStore(storeId, jwt);
        if (!store.getVersion().equals(request.version())) {
            throw new OptimisticLockingFailureException("Stale store version");
        }
        applyProfile(store, request);
        store.setPickupExpiryDelayMin(request.pickupExpiryDelayMin());
        // Without this, an unchanged profile sends no UPDATE: a change committed by another request
        // after our read would go unnoticed, and we would answer 200 without applying this profile.
        store.markUpdated();
        return StoreResponse.from(stores.saveAndFlush(store));
    }

    private static void applyProfile(Store store, StoreProfile profile) {
        store.setName(profile.name());
        store.setDescription(profile.description());
        store.setAddress(profile.address());
        store.setLatitude(rounded(profile.latitude()));
        store.setLongitude(rounded(profile.longitude()));
    }

    private static BigDecimal rounded(BigDecimal coordinate) {
        return coordinate == null ? null : coordinate.setScale(COORDINATE_SCALE, RoundingMode.HALF_UP);
    }

    private static boolean violates(DataIntegrityViolationException e, String constraint) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && constraint.equalsIgnoreCase(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
