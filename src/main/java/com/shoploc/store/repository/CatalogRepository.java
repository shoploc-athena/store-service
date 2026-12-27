package com.shoploc.store.repository;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CatalogRepository extends Repository<Article, UUID> {

    @Query(value = """
            select a.id
            from Article a
            join Store s on s.id = a.storeId
            where a.published = true and s.status = com.shoploc.store.entity.StoreStatus.ACTIVE
              and a.storeId = coalesce(:storeId, a.storeId)
            order by a.name asc, a.id asc
            """,
            countQuery = """
            select count(a)
            from Article a
            join Store s on s.id = a.storeId
            where a.published = true and s.status = com.shoploc.store.entity.StoreStatus.ACTIVE
              and a.storeId = coalesce(:storeId, a.storeId)
            """)
    Page<UUID> findPublishedIds(@Param("storeId") UUID storeId, Pageable pageable);

    @Query("""
            select a.id as id, s.id as storeId, s.name as storeName, a.name as name,
                a.description as description, a.priceCents as priceCents, a.type as type,
                case when a.type = com.shoploc.store.entity.ArticleType.SERVICE
                     or stock.availableQuantity > 0 then true else false end as inStock,
                image.id as imageId
            from Article a
            join Store s on s.id = a.storeId
            left join Stock stock on stock.articleId = a.id
            left join ArticleImage image on image.articleId = a.id
            where a.id in :ids
              and a.published = true and s.status = com.shoploc.store.entity.StoreStatus.ACTIVE
            order by a.name asc, a.id asc, image.createdAt asc, image.id asc
            """)
    List<ArticleWithImage> findWithImages(@Param("ids") List<UUID> ids);

    interface ArticleWithImage {
        UUID getId();
        UUID getStoreId();
        String getStoreName();
        String getName();
        String getDescription();
        Long getPriceCents();
        ArticleType getType();
        Boolean getInStock();
        UUID getImageId();
    }
}
