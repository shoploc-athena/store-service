package com.shoploc.store.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.shoploc.store.entity.StoreOpeningHours;

public interface StoreOpeningHoursRepository extends JpaRepository<StoreOpeningHours, UUID> {

    /** The week of a store, sorted by day (1 = Monday) then by opening time. */
    List<StoreOpeningHours> findByStoreIdOrderByDayOfWeekAscOpenTimeAsc(UUID storeId);

    /** Removes every range of a store, in one statement. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from StoreOpeningHours h where h.storeId = :storeId")
    int deleteByStoreId(@Param("storeId") UUID storeId);
}
