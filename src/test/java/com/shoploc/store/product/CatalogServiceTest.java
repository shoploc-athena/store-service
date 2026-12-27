package com.shoploc.store.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.dto.CatalogArticle;
import com.shoploc.store.repository.CatalogRepository;
import com.shoploc.store.service.CatalogService;

class CatalogServiceTest {

    private final CatalogRepository repository = mock(CatalogRepository.class);
    private final CatalogService service = new CatalogService(repository);

    @Test
    void emptyResultReturnsEmptyPage() {
        UUID storeId = UUID.randomUUID();
        var pageable = PageRequest.of(0, 20);
        when(repository.findPublishedIds(storeId, pageable)).thenReturn(new PageImpl<>(List.of(), pageable, 0));

        Page<CatalogArticle> result = service.list(storeId, 0, 20);

        assertThat(result).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    @Test
    void singleArticleWithoutImagesIsIncluded() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        var pageable = PageRequest.of(0, 20);

        when(repository.findPublishedIds(storeId, pageable))
                .thenReturn(new PageImpl<>(List.of(articleId), pageable, 1));

        CatalogRepository.ArticleWithImage row = mock(CatalogRepository.ArticleWithImage.class);
        when(row.getId()).thenReturn(articleId);
        when(row.getStoreId()).thenReturn(storeId);
        when(row.getStoreName()).thenReturn("Active Shop");
        when(row.getName()).thenReturn("Bread");
        when(row.getDescription()).thenReturn("Fresh bread");
        when(row.getPriceCents()).thenReturn(125L);
        when(row.getType()).thenReturn(ArticleType.PRODUCT);
        when(row.getInStock()).thenReturn(true);
        when(row.getImageId()).thenReturn(null);

        when(repository.findWithImages(List.of(articleId))).thenReturn(List.of(row));

        Page<CatalogArticle> result = service.list(storeId, 0, 20);

        assertThat(result).hasSize(1);
        assertThat(result.getContent().get(0).name()).isEqualTo("Bread");
        assertThat(result.getContent().get(0).images()).isEmpty();
        assertThat(result.getTotalElements()).isOne();
    }

    @Test
    void multipleImagesForSingleArticleAreGrouped() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        UUID imageId1 = UUID.randomUUID();
        UUID imageId2 = UUID.randomUUID();
        var pageable = PageRequest.of(0, 20);

        when(repository.findPublishedIds(storeId, pageable))
                .thenReturn(new PageImpl<>(List.of(articleId), pageable, 1));

        CatalogRepository.ArticleWithImage row1 = mock(CatalogRepository.ArticleWithImage.class);
        when(row1.getId()).thenReturn(articleId);
        when(row1.getStoreId()).thenReturn(storeId);
        when(row1.getStoreName()).thenReturn("Active Shop");
        when(row1.getName()).thenReturn("Bread");
        when(row1.getDescription()).thenReturn("Fresh bread");
        when(row1.getPriceCents()).thenReturn(125L);
        when(row1.getType()).thenReturn(ArticleType.PRODUCT);
        when(row1.getInStock()).thenReturn(true);
        when(row1.getImageId()).thenReturn(imageId1);

        CatalogRepository.ArticleWithImage row2 = mock(CatalogRepository.ArticleWithImage.class);
        when(row2.getId()).thenReturn(articleId);
        when(row2.getStoreId()).thenReturn(storeId);
        when(row2.getStoreName()).thenReturn("Active Shop");
        when(row2.getName()).thenReturn("Bread");
        when(row2.getDescription()).thenReturn("Fresh bread");
        when(row2.getPriceCents()).thenReturn(125L);
        when(row2.getType()).thenReturn(ArticleType.PRODUCT);
        when(row2.getInStock()).thenReturn(true);
        when(row2.getImageId()).thenReturn(imageId2);

        when(repository.findWithImages(List.of(articleId))).thenReturn(List.of(row1, row2));

        Page<CatalogArticle> result = service.list(storeId, 0, 20);

        assertThat(result).hasSize(1);
        assertThat(result.getContent().get(0).images()).hasSize(2);
        assertThat(result.getContent().get(0).images().stream().map(CatalogArticle.Image::id))
                .containsExactly(imageId1, imageId2);
    }

    @Test
    void paginationPreservesTotalCount() {
        UUID storeId = UUID.randomUUID();
        UUID articleId1 = UUID.randomUUID();
        var pageable = PageRequest.of(0, 1);

        when(repository.findPublishedIds(storeId, pageable))
                .thenReturn(new PageImpl<>(List.of(articleId1), pageable, 2));

        CatalogRepository.ArticleWithImage row = mock(CatalogRepository.ArticleWithImage.class);
        when(row.getId()).thenReturn(articleId1);
        when(row.getStoreId()).thenReturn(storeId);
        when(row.getStoreName()).thenReturn("Shop");
        when(row.getName()).thenReturn("Item");
        when(row.getDescription()).thenReturn("Desc");
        when(row.getPriceCents()).thenReturn(100L);
        when(row.getType()).thenReturn(ArticleType.SERVICE);
        when(row.getInStock()).thenReturn(true);
        when(row.getImageId()).thenReturn(null);

        when(repository.findWithImages(List.of(articleId1))).thenReturn(List.of(row));

        Page<CatalogArticle> result = service.list(storeId, 0, 1);

        assertThat(result).hasSize(1);
        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.getNumber()).isZero();
        assertThat(result.getSize()).isOne();
    }

    @Test
    void multipleArticlesEachWithMultipleImages() {
        UUID storeId = UUID.randomUUID();
        UUID article1 = UUID.randomUUID();
        UUID article2 = UUID.randomUUID();
        UUID img1 = UUID.randomUUID();
        UUID img2 = UUID.randomUUID();
        UUID img3 = UUID.randomUUID();
        var pageable = PageRequest.of(0, 20);

        when(repository.findPublishedIds(storeId, pageable))
                .thenReturn(new PageImpl<>(List.of(article1, article2), pageable, 2));

        CatalogRepository.ArticleWithImage row1a = mock(CatalogRepository.ArticleWithImage.class);
        when(row1a.getId()).thenReturn(article1);
        when(row1a.getStoreId()).thenReturn(storeId);
        when(row1a.getStoreName()).thenReturn("Shop");
        when(row1a.getName()).thenReturn("Bread");
        when(row1a.getDescription()).thenReturn("Desc");
        when(row1a.getPriceCents()).thenReturn(100L);
        when(row1a.getType()).thenReturn(ArticleType.PRODUCT);
        when(row1a.getInStock()).thenReturn(true);
        when(row1a.getImageId()).thenReturn(img1);

        CatalogRepository.ArticleWithImage row1b = mock(CatalogRepository.ArticleWithImage.class);
        when(row1b.getId()).thenReturn(article1);
        when(row1b.getStoreId()).thenReturn(storeId);
        when(row1b.getStoreName()).thenReturn("Shop");
        when(row1b.getName()).thenReturn("Bread");
        when(row1b.getDescription()).thenReturn("Desc");
        when(row1b.getPriceCents()).thenReturn(100L);
        when(row1b.getType()).thenReturn(ArticleType.PRODUCT);
        when(row1b.getInStock()).thenReturn(true);
        when(row1b.getImageId()).thenReturn(img2);

        CatalogRepository.ArticleWithImage row2a = mock(CatalogRepository.ArticleWithImage.class);
        when(row2a.getId()).thenReturn(article2);
        when(row2a.getStoreId()).thenReturn(storeId);
        when(row2a.getStoreName()).thenReturn("Shop");
        when(row2a.getName()).thenReturn("Cake");
        when(row2a.getDescription()).thenReturn("Desc");
        when(row2a.getPriceCents()).thenReturn(200L);
        when(row2a.getType()).thenReturn(ArticleType.PRODUCT);
        when(row2a.getInStock()).thenReturn(true);
        when(row2a.getImageId()).thenReturn(img3);

        when(repository.findWithImages(List.of(article1, article2)))
                .thenReturn(List.of(row1a, row1b, row2a));

        Page<CatalogArticle> result = service.list(storeId, 0, 20);

        assertThat(result).hasSize(2);
        assertThat(result.getContent().get(0).name()).isEqualTo("Bread");
        assertThat(result.getContent().get(0).images()).hasSize(2);
        assertThat(result.getContent().get(1).name()).isEqualTo("Cake");
        assertThat(result.getContent().get(1).images()).hasSize(1);
    }
}
