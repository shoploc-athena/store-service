package com.shoploc.store.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.shoploc.store.exception.StoreAlreadyExistsException;
import com.shoploc.store.exception.StoreNotFoundException;
import com.shoploc.store.dto.CreateStoreRequest;
import com.shoploc.store.dto.PublicStoreResponse;
import com.shoploc.store.dto.StoreResponse;
import com.shoploc.store.dto.StoreProfile;
import com.shoploc.store.dto.UpdateStoreRequest;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.StoreRepository;

@Service
public class StoreService {

    /** Proposed value, to be confirmed by the PO. */
    public static final int DEFAULT_PICKUP_EXPIRY_DELAY_MIN = 60;

    private static final int COORDINATE_SCALE = 6;
    private static final String ONE_STORE_PER_OWNER = "store_owner_unique";

    private final StoreRepository stores;
    private final StoreOwnershipChecker ownership;
    private final Clock clock;

    public StoreService(StoreRepository stores, StoreOwnershipChecker ownership, Clock clock) {
        this.stores = stores;
        this.ownership = ownership;
        this.clock = clock;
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
     * Every accepted update increases the version once, even if the profile is the same.
     */
    @Transactional
    public StoreResponse update(UUID storeId, Jwt jwt, UpdateStoreRequest request) {
        ownership.requireOwnedStore(storeId, jwt);
        // The version is checked by the UPDATE itself (where version = ?), which always runs:
        // an unchanged profile cannot skip the check, whatever the clock says.
        int updated = stores.updateProfileIfVersion(storeId, request.version(),
                request.name(), request.description(), request.address(),
                rounded(request.latitude()), rounded(request.longitude()),
                request.pickupExpiryDelayMin(), OffsetDateTime.now(clock));
        if (updated == 0) {
            throw new OptimisticLockingFailureException("Stale store version");
        }
        return stores.findById(storeId).map(StoreResponse::from)
                .orElseThrow(() -> new StoreNotFoundException(storeId));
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
