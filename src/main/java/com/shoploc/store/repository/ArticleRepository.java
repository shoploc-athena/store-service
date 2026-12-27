package com.shoploc.store.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import com.shoploc.store.entity.Article;

public interface ArticleRepository extends JpaRepository<Article, UUID> {
    Page<Article> findByStoreId(UUID storeId, Pageable pageable);
    @Lock(LockModeType.OPTIMISTIC)
    Optional<Article> findByIdAndStoreId(UUID id, UUID storeId);

    /** Locks the article row until the end of the transaction (used to count the images safely). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Article a where a.id = :id and a.storeId = :storeId")
    Optional<Article> lockByIdAndStoreId(@Param("id") UUID id, @Param("storeId") UUID storeId);
}