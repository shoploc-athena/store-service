package com.shoploc.store.product;

import com.shoploc.store.store.Article;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CatalogRepository extends Repository<Article, UUID> {

    @Query(value = """
            select new com.shoploc.store.product.CatalogArticle(
                a.id, s.id, s.name, a.name, a.description, a.priceCents, a.type,
                case when a.type = com.shoploc.store.store.ArticleType.SERVICE
                     or stock.availableQuantity > 0 then true else false end)
            from Article a
            join Store s on s.id = a.storeId
            left join Stock stock on stock.articleId = a.id
            where a.published = true and s.status = com.shoploc.store.store.StoreStatus.ACTIVE
              and a.storeId = coalesce(:storeId, a.storeId)
            order by a.name asc, a.id asc
            """,
            countQuery = """
            select count(a)
            from Article a
            join Store s on s.id = a.storeId
            where a.published = true and s.status = com.shoploc.store.store.StoreStatus.ACTIVE
              and a.storeId = coalesce(:storeId, a.storeId)
            """)
    Page<CatalogArticle> findPublishedInActiveStores(@Param("storeId") UUID storeId, Pageable pageable);
}
