package com.shoploc.store.store;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {
    List<StockReservation> findByOrderId(UUID orderId);

    Optional<StockReservation> findByOrderIdAndArticleId(UUID orderId, UUID articleId);

    Optional<StockReservation> findByIdAndArticleId(UUID id, UUID articleId);
}
