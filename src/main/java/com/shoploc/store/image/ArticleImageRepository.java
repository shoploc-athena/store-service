package com.shoploc.store.image;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ArticleImageRepository extends JpaRepository<ArticleImage, UUID> {

    long countByArticleId(UUID articleId);

    Optional<ArticleImage> findByIdAndArticleId(UUID id, UUID articleId);
}
