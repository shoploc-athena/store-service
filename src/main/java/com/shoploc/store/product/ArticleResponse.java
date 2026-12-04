package com.shoploc.store.product;

import java.util.UUID;
import com.shoploc.store.store.ArticleType;

public record ArticleResponse(
    UUID id,
    UUID storeId,
    String name,
    String description,
    Long priceCents,
    ArticleType type,
    Boolean published
) {}
