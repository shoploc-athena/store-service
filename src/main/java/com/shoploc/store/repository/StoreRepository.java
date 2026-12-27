package com.shoploc.store.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import com.shoploc.store.entity.Store;

public interface StoreRepository extends JpaRepository<Store, UUID> {

    boolean existsByOwnerId(UUID ownerId);

    Optional<Store> findByOwnerId(UUID ownerId);

    /** Locks the store row until the end of the transaction (used to replace the opening hours safely). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Store s where s.id = :id")
    Optional<Store> lockById(@Param("id") UUID id);

    /**
     * Replaces the profile and increases the version, only if the version is still the given one.
     * The version is checked by this UPDATE itself, which always runs: it does not depend on what
     * changed, on Hibernate's dirty checking or on the clock. Returns 0 when the version is stale.
     * A concurrent UPDATE of the same row waits for this transaction, then finds the new version.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Store s
            set s.name = :name, s.description = :description, s.address = :address,
                s.latitude = :latitude, s.longitude = :longitude,
                s.pickupExpiryDelayMin = :pickupExpiryDelayMin,
                s.updatedAt = :updatedAt, s.version = s.version + 1
            where s.id = :id and s.version = :version
            """)
    int updateProfileIfVersion(@Param("id") UUID id, @Param("version") Integer version,
                               @Param("name") String name, @Param("description") String description,
                               @Param("address") String address, @Param("latitude") BigDecimal latitude,
                               @Param("longitude") BigDecimal longitude,
                               @Param("pickupExpiryDelayMin") Integer pickupExpiryDelayMin,
                               @Param("updatedAt") OffsetDateTime updatedAt);
}
