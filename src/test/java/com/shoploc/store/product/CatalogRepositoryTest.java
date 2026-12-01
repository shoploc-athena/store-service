package com.shoploc.store.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.store.Article;
import com.shoploc.store.store.ArticleType;
import com.shoploc.store.store.Stock;
import com.shoploc.store.store.Store;
import com.shoploc.store.store.StoreStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class CatalogRepositoryTest {
    @Autowired CatalogRepository catalog;
    @Autowired EntityManager entityManager;
    @Autowired EntityManagerFactory entityManagerFactory;

    private Store active;
    private Store other;

    @BeforeEach
    void setUp() {
        active = store("Active", StoreStatus.ACTIVE);
        other = store("Other", StoreStatus.ACTIVE);
        Store disabled = store("Disabled", StoreStatus.DISABLED);
        article(active, "Bread", ArticleType.PRODUCT, true, 3);
        article(active, "Cake", ArticleType.PRODUCT, true, 0);
        article(active, "Delivery", ArticleType.SERVICE, true, null);
        article(active, "Hidden", ArticleType.SERVICE, false, null);
        article(disabled, "Disabled item", ArticleType.SERVICE, true, null);
        article(other, "Apples", ArticleType.SERVICE, true, null);
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void filtersPublishedArticlesFromActiveStoresAndComputesAvailability() {
        var result = catalog.findPublishedInActiveStores(null, PageRequest.of(0, 20));

        assertThat(result.getContent()).extracting(CatalogArticle::name)
                .containsExactly("Apples", "Bread", "Cake", "Delivery");
        CatalogArticle bread = result.getContent().get(1);
        assertThat(bread.storeId()).isEqualTo(active.getId());
        assertThat(bread.storeName()).isEqualTo("Active");
        assertThat(bread.description()).isEqualTo("Description");
        assertThat(bread.priceCents()).isEqualTo(125);
        assertThat(bread.type()).isEqualTo(ArticleType.PRODUCT);
        assertThat(bread.inStock()).isTrue();
        assertThat(result.getContent().get(2).inStock()).isFalse();
        assertThat(result.getContent().get(3).inStock()).isTrue();
    }

    @Test
    void filtersByStoreAndPaginatesInNameOrder() {
        var first = catalog.findPublishedInActiveStores(active.getId(), PageRequest.of(0, 2));
        var second = catalog.findPublishedInActiveStores(active.getId(), PageRequest.of(1, 2));
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getContent()).extracting(CatalogArticle::name).containsExactly("Bread", "Cake");
        assertThat(second.getContent()).extracting(CatalogArticle::name).containsExactly("Delivery");
        assertThat(catalog.findPublishedInActiveStores(UUID.randomUUID(), PageRequest.of(0, 20))).isEmpty();
    }

    @Test
    void queryCountDoesNotGrowWithTheNumberOfArticles() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean previouslyEnabled = statistics.isStatisticsEnabled();
        try {
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            catalog.findPublishedInActiveStores(null, PageRequest.of(0, 1));
            long oneArticle = statistics.getPrepareStatementCount();
            entityManager.clear();
            statistics.clear();
            catalog.findPublishedInActiveStores(null, PageRequest.of(0, 3));
            long threeArticles = statistics.getPrepareStatementCount();
            assertThat(oneArticle).isEqualTo(2);
            assertThat(threeArticles).isEqualTo(oneArticle);
        } finally {
            statistics.setStatisticsEnabled(previouslyEnabled);
        }
    }

    private Store store(String name, StoreStatus status) {
        Store store = new Store(UUID.randomUUID(), name, "Address", status, 30);
        entityManager.persist(store);
        return store;
    }

    private void article(Store store, String name, ArticleType type, boolean published, Integer quantity) {
        Article article = new Article(store.getId(), name, 125L, type);
        article.setDescription("Description");
        article.setPublished(published);
        entityManager.persist(article);
        if (quantity != null) {
            Stock stock = new Stock(article.getId());
            stock.setAvailableQuantity(quantity);
            entityManager.persist(stock);
        }
    }
}
