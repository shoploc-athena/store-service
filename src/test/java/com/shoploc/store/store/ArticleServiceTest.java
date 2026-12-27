package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.service.ArticleService;
import com.shoploc.store.service.StoreOwnershipChecker;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import com.shoploc.store.exception.ArticleNotFoundException;

class ArticleServiceTest {

    private final StoreOwnershipChecker ownership = mock(StoreOwnershipChecker.class);
    private final ArticleRepository articles = mock(ArticleRepository.class);
    private final StockRepository stocks = mock(StockRepository.class);
    private final ArticleService service = new ArticleService(ownership, articles, stocks);

    private Jwt tokenOf(UUID user) {
        return Jwt.withTokenValue("token").header("alg", "HS256").subject(user.toString()).build();
    }

    @Test
    void createProductArticleWithStock() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        Article article = mock(Article.class);
        when(article.getId()).thenReturn(articleId);
        when(article.getName()).thenReturn("Bread");
        when(article.getDescription()).thenReturn("Fresh bread");
        when(article.getPriceCents()).thenReturn(125L);
        when(article.getType()).thenReturn(ArticleType.PRODUCT);
        when(article.getPublished()).thenReturn(true);
        when(article.getVersion()).thenReturn(0);

        Stock stock = mock(Stock.class);
        when(stock.getArticleId()).thenReturn(articleId);
        when(stock.getAvailableQuantity()).thenReturn(50);
        when(stock.getReservedQuantity()).thenReturn(0);

        Store store = new Store(userId, "Shop", "Addr", StoreStatus.ACTIVE, 30);
        when(ownership.requireOwnedStore(storeId, token)).thenReturn(store);
        when(articles.saveAndFlush(any(Article.class))).thenReturn(article);
        when(stocks.saveAndFlush(any(Stock.class))).thenReturn(stock);

        ArticleService.ArticleResponse result = service.create(storeId, token,
                new ArticleService.CreateDetails("Bread", "Fresh bread", 125L, ArticleType.PRODUCT, true, 50));

        assertThat(result.id()).isEqualTo(articleId);
        assertThat(result.name()).isEqualTo("Bread");
        assertThat(result.type()).isEqualTo(ArticleType.PRODUCT);
        assertThat(result.published()).isTrue();
        assertThat(result.availableQuantity()).isEqualTo(50);
        assertThat(result.reservedQuantity()).isZero();
        verify(stocks).saveAndFlush(any(Stock.class));
    }

    @Test
    void createServiceArticleWithoutStock() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        Article article = mock(Article.class);
        when(article.getId()).thenReturn(articleId);
        when(article.getName()).thenReturn("Delivery");
        when(article.getDescription()).thenReturn("Delivery service");
        when(article.getPriceCents()).thenReturn(500L);
        when(article.getType()).thenReturn(ArticleType.SERVICE);
        when(article.getPublished()).thenReturn(true);
        when(article.getVersion()).thenReturn(0);

        Store store = new Store(userId, "Shop", "Addr", StoreStatus.ACTIVE, 30);
        when(ownership.requireOwnedStore(storeId, token)).thenReturn(store);
        when(articles.saveAndFlush(any(Article.class))).thenReturn(article);

        ArticleService.ArticleResponse result = service.create(storeId, token,
                new ArticleService.CreateDetails("Delivery", "Delivery service", 500L, ArticleType.SERVICE, true, 0));

        assertThat(result.id()).isEqualTo(articleId);
        assertThat(result.type()).isEqualTo(ArticleType.SERVICE);
        assertThat(result.availableQuantity()).isNull();
        assertThat(result.reservedQuantity()).isNull();
        verify(stocks, never()).saveAndFlush(any());
    }

    @Test
    void createWithUnauthorizedStoreThrows() {
        UUID storeId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        when(ownership.requireOwnedStore(storeId, token)).thenThrow(new AccessDeniedException("Not owner"));

        var details = new ArticleService.CreateDetails("Bread", "Desc", 125L, ArticleType.PRODUCT, true, 50);
        assertThatThrownBy(() -> service.create(storeId, token, details))
                .isInstanceOf(AccessDeniedException.class);
        verify(articles, never()).saveAndFlush(any());
    }

    @Test
    void updateArticleSucceedsWithCorrectVersion() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        Article article = mock(Article.class);
        when(article.getId()).thenReturn(articleId);
        when(article.getName()).thenReturn("Bread");
        when(article.getDescription()).thenReturn("Fresh bread");
        when(article.getPriceCents()).thenReturn(150L);
        when(article.getType()).thenReturn(ArticleType.PRODUCT);
        when(article.getPublished()).thenReturn(false);
        when(article.getVersion()).thenReturn(1);

        Stock stock = mock(Stock.class);
        when(stock.getArticleId()).thenReturn(articleId);
        when(stock.getAvailableQuantity()).thenReturn(50);
        when(stock.getReservedQuantity()).thenReturn(0);

        Store store = new Store(userId, "Shop", "Addr", StoreStatus.ACTIVE, 30);
        when(ownership.requireOwnedStore(storeId, token)).thenReturn(store);
        when(articles.findByIdAndStoreId(articleId, storeId)).thenReturn(Optional.of(article));
        when(articles.saveAndFlush(any(Article.class))).thenReturn(article);
        when(stocks.findById(articleId)).thenReturn(Optional.of(stock));

        ArticleService.ArticleResponse result = service.update(storeId, articleId, token,
                new ArticleService.UpdateDetails("Bread", "Updated desc", 150L, false, 1));

        assertThat(result.name()).isEqualTo("Bread");
        verify(articles).saveAndFlush(any(Article.class));
    }

    @Test
    void updateWithStaleVersionThrows() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        Article article = mock(Article.class);
        when(article.getVersion()).thenReturn(2);

        Store store = new Store(userId, "Shop", "Addr", StoreStatus.ACTIVE, 30);
        when(ownership.requireOwnedStore(storeId, token)).thenReturn(store);
        when(articles.findByIdAndStoreId(articleId, storeId)).thenReturn(Optional.of(article));

        var details = new ArticleService.UpdateDetails("Bread", "Desc", 125L, true, 1);
        assertThatThrownBy(() -> service.update(storeId, articleId, token, details))
                .isInstanceOf(OptimisticLockingFailureException.class)
                .hasMessage("Stale article version");
        verify(articles, never()).saveAndFlush(any());
    }

    @Test
    void updateNonExistentArticleThrows() {
        UUID storeId = UUID.randomUUID();
        UUID articleId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        Store store = new Store(userId, "Shop", "Addr", StoreStatus.ACTIVE, 30);
        when(ownership.requireOwnedStore(storeId, token)).thenReturn(store);
        when(articles.findByIdAndStoreId(articleId, storeId)).thenReturn(Optional.empty());

        var details = new ArticleService.UpdateDetails("Bread", "Desc", 125L, true, 1);
        assertThatThrownBy(() -> service.update(storeId, articleId, token, details))
                .isInstanceOf(ArticleNotFoundException.class);
    }

    @Test
    void listArticlesReturnsProductsWithStockAndServicesWithoutStock() {
        UUID storeId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);

        UUID productId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();

        Article product = mock(Article.class);
        when(product.getId()).thenReturn(productId);
        when(product.getStoreId()).thenReturn(storeId);
        when(product.getName()).thenReturn("Bread");
        when(product.getType()).thenReturn(ArticleType.PRODUCT);
        when(product.getPublished()).thenReturn(true);
        when(product.getVersion()).thenReturn(0);

        Article deliveryService = mock(Article.class);
        when(deliveryService.getId()).thenReturn(serviceId);
        when(deliveryService.getStoreId()).thenReturn(storeId);
        when(deliveryService.getName()).thenReturn("Delivery");
        when(deliveryService.getType()).thenReturn(ArticleType.SERVICE);
        when(deliveryService.getPublished()).thenReturn(true);
        when(deliveryService.getVersion()).thenReturn(0);

        Stock stock = mock(Stock.class);
        when(stock.getArticleId()).thenReturn(productId);
        when(stock.getAvailableQuantity()).thenReturn(50);
        when(stock.getReservedQuantity()).thenReturn(0);

        var pageable = PageRequest.of(0, 20);
        var page = new PageImpl<>(List.of(product, deliveryService), pageable, 2);

        Store store = new Store(userId, "Shop", "Addr", StoreStatus.ACTIVE, 30);
        when(ownership.requireOwnedStore(storeId, token)).thenReturn(store);
        when(articles.findByStoreId(storeId, pageable)).thenReturn(page);
        when(stocks.findAllById(List.of(productId))).thenReturn(List.of(stock));

        Page<ArticleService.ArticleResponse> result = this.service.list(storeId, token, pageable);

        assertThat(result).hasSize(2);
        assertThat(result.getContent().get(0).type()).isEqualTo(ArticleType.PRODUCT);
        assertThat(result.getContent().get(0).availableQuantity()).isEqualTo(50);
        assertThat(result.getContent().get(1).type()).isEqualTo(ArticleType.SERVICE);
        assertThat(result.getContent().get(1).availableQuantity()).isNull();
    }

    @Test
    void listWithUnauthorizedStoreThrows() {
        UUID storeId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Jwt token = tokenOf(userId);
        var pageable = PageRequest.of(0, 20);

        when(ownership.requireOwnedStore(storeId, token)).thenThrow(new AccessDeniedException("Not owner"));

        assertThatThrownBy(() -> this.service.list(storeId, token, pageable))
                .isInstanceOf(AccessDeniedException.class);
    }
}
