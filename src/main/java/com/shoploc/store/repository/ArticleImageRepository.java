package com.shoploc.store.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import com.shoploc.store.entity.ArticleImage;

public interface ArticleImageRepository extends JpaRepository<ArticleImage, UUID> {

    long countByArticleId(UUID articleId);

    Optional<ArticleImage> findByIdAndArticleId(UUID id, UUID articleId);
}
