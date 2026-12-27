package com.shoploc.store.service;

import com.shoploc.store.dto.CatalogArticle;
import com.shoploc.store.repository.CatalogRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {

    private final CatalogRepository repository;

    public CatalogService(CatalogRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public Page<CatalogArticle> list(UUID storeId, int page, int size) {
        var pageable = PageRequest.of(page, size);
        // Page IDs first: limiting joined image rows would truncate articles or their images.
        Page<UUID> ids = repository.findPublishedIds(storeId, pageable);
        if (ids.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, ids.getTotalElements());
        }

        Map<UUID, CatalogArticle> articles = new LinkedHashMap<>();
        for (var row : repository.findWithImages(ids.getContent())) {
            CatalogArticle article = articles.computeIfAbsent(row.getId(), id -> new CatalogArticle(
                    id, row.getStoreId(), row.getStoreName(), row.getName(), row.getDescription(),
                    row.getPriceCents(), row.getType(), row.getInStock(), new ArrayList<>()));
            if (row.getImageId() != null) {
                article.images().add(new CatalogArticle.Image(row.getImageId(),
                        ArticleImageService.publicUrl(row.getId(), row.getImageId())));
            }
        }
        return new PageImpl<>(new ArrayList<>(articles.values()), pageable, ids.getTotalElements());
    }
}
