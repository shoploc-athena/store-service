package com.shoploc.store.product;

import com.shoploc.store.store.ArticleType;
import java.util.UUID;

public record CatalogArticle(UUID id, UUID storeId, String storeName, String name, String description,
        Long priceCents, ArticleType type, Boolean inStock) {
}
