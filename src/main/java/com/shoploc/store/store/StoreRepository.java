package com.shoploc.store.store;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface StoreRepository extends JpaRepository<Store, UUID> {

    boolean existsByOwnerId(UUID ownerId);

    Optional<Store> findByOwnerId(UUID ownerId);
}
