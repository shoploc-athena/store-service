package com.shoploc.store.service;

import java.util.List;
import java.util.UUID;
import com.shoploc.store.exception.StoreNotFoundException;
import com.shoploc.store.dto.OpeningHoursRange;
import com.shoploc.store.entity.StoreOpeningHours;
import com.shoploc.store.repository.StoreOpeningHoursRepository;
import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.entity.StoreStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Usual opening hours of a store: a week of ranges, read by everyone and replaced as a whole by the owner. */
@Service
public class OpeningHoursService {

    private final StoreRepository stores;
    private final StoreOpeningHoursRepository hours;
    private final StoreOwnershipChecker ownership;

    public OpeningHoursService(StoreRepository stores, StoreOpeningHoursRepository hours,
                               StoreOwnershipChecker ownership) {
        this.stores = stores;
        this.hours = hours;
        this.ownership = ownership;
    }

    /**
     * The week of a store, sorted by day then opening time. Same visibility as the public page of the
     * store: a disabled store is only visible to its owner ({@code callerId} may be null).
     */
    @Transactional(readOnly = true)
    public List<OpeningHoursRange> read(UUID storeId, UUID callerId) {
        stores.findById(storeId)
                .filter(store -> store.getStatus() == StoreStatus.ACTIVE || store.getOwnerId().equals(callerId))
                .orElseThrow(() -> new StoreNotFoundException(storeId));
        return sortedWeek(storeId);
    }

    /**
     * Replaces the whole week of a store owned by the caller, in one transaction. An invalid list throws
     * InvalidOpeningHoursException and the saved week is kept. The store row is locked first, so two
     * replacements at the same time are applied one after the other and never mixed.
     */
    @Transactional
    public List<OpeningHoursRange> replace(UUID storeId, Jwt jwt, List<OpeningHoursRange> ranges) {
        ownership.requireOwnedStore(storeId, jwt);
        List<StoreOpeningHours> week = OpeningHoursRules.validate(storeId, ranges);
        stores.lockById(storeId).orElseThrow(() -> new StoreNotFoundException(storeId));
        hours.deleteByStoreId(storeId);
        hours.saveAllAndFlush(week);
        return sortedWeek(storeId);
    }

    private List<OpeningHoursRange> sortedWeek(UUID storeId) {
        return hours.findByStoreIdOrderByDayOfWeekAscOpenTimeAsc(storeId).stream()
                .map(OpeningHoursRange::from)
                .toList();
    }
}
