package com.shoploc.store.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.shoploc.store.entity.StockReservation;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {
    List<StockReservation> findByOrderId(UUID orderId);

    /**
     * Waits until no other transaction holds the lock of this order, then holds it until the current transaction
     * ends (commit or rollback). Calls for the same order are then handled one after the other.
     */
    default void lockOrder(UUID orderId) {
        lockKey(orderId.getMostSignificantBits() ^ orderId.getLeastSignificantBits());
    }

    /** PostgreSQL advisory lock held until the end of the transaction. Two orders sharing a key only wait. */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(:key)", nativeQuery = true)
    int lockKey(@Param("key") long key);

    Optional<StockReservation> findByOrderIdAndArticleId(UUID orderId, UUID articleId);

    Optional<StockReservation> findByIdAndArticleId(UUID id, UUID articleId);
}
