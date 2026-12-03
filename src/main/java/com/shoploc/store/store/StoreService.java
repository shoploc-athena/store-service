package com.shoploc.store.store;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.shoploc.store.exception.StoreAlreadyExistsException;

@Service
public class StoreService {

    /** Proposed value, to be confirmed by the PO. */
    static final int DEFAULT_PICKUP_EXPIRY_DELAY_MIN = 60;

    private static final int COORDINATE_SCALE = 6;
    private static final String ONE_STORE_PER_OWNER = "store_owner_unique";

    private final StoreRepository stores;

    public StoreService(StoreRepository stores) {
        this.stores = stores;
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
        store.setDescription(request.description());
        store.setLatitude(rounded(request.latitude()));
        store.setLongitude(rounded(request.longitude()));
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
