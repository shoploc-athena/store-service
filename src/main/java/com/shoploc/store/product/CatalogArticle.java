package com.shoploc.store.product;

import com.shoploc.store.store.ArticleType;
import java.util.List;
import java.util.UUID;

public record CatalogArticle(UUID id, UUID storeId, String storeName, String name, String description,
        Long priceCents, ArticleType type, Boolean inStock, List<Image> images) {

    public record Image(UUID id, String url) {
    }
}
