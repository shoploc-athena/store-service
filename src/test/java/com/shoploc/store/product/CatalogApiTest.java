package com.shoploc.store.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.entity.ArticleImage;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class CatalogApiTest {

    @Autowired MockMvc mvc;
    @Autowired EntityManager entityManager;
    @Autowired EntityManagerFactory entityManagerFactory;

    private Store active;
    private Article bread;
    private ArticleImage firstImage;

    @BeforeEach
    void setUp() {
        active = store("Active", StoreStatus.ACTIVE);
        Store other = store("Other", StoreStatus.ACTIVE);
        Store disabled = store("Disabled", StoreStatus.DISABLED);
        bread = article(active, "Bread", ArticleType.PRODUCT, true, 7);
        article(active, "Cake", ArticleType.PRODUCT, true, 0);
        article(active, "Delivery", ArticleType.SERVICE, true, null);
        article(active, "Hidden", ArticleType.SERVICE, false, null);
        article(disabled, "Disabled item", ArticleType.PRODUCT, true, 9);
        Article apples = article(other, "Apples", ArticleType.PRODUCT, true, 2);
        firstImage = image(bread);
        image(bread);
        image(bread);
        image(apples);
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void exposesOnlyPublishedArticlesOfActiveStoresWithoutAuthentication() throws Exception {
        mvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("Apples", "Bread", "Cake", "Delivery")))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void returnsThePublicContractWithCompleteImagesAndNoExactQuantities() throws Exception {
        mvc.perform(get("/api/products").param("storeId", active.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0]", aMapWithSize(9)))
                .andExpect(jsonPath("$.content[0].id").value(bread.getId().toString()))
                .andExpect(jsonPath("$.content[0].storeId").value(active.getId().toString()))
                .andExpect(jsonPath("$.content[0].storeName").value("Active"))
                .andExpect(jsonPath("$.content[0].description").value("Description"))
                .andExpect(jsonPath("$.content[0].priceCents").value(125))
                .andExpect(jsonPath("$.content[0].type").value("PRODUCT"))
                .andExpect(jsonPath("$.content[0].inStock").value(true))
                .andExpect(jsonPath("$.content[0].images.length()").value(3))
                .andExpect(jsonPath("$.content[0].images[0]", aMapWithSize(2)))
                .andExpect(jsonPath("$.content[0].images[*].id", hasItem(firstImage.getId().toString())))
                .andExpect(jsonPath("$.content[0].images[*].url",
                        hasItem("/api/articles/" + bread.getId() + "/images/" + firstImage.getId())))
                .andExpect(jsonPath("$.content[0].availableQuantity").doesNotExist())
                .andExpect(jsonPath("$.content[0].reservedQuantity").doesNotExist())
                .andExpect(jsonPath("$.content[1].inStock").value(false))
                .andExpect(jsonPath("$.content[1].images").isEmpty())
                .andExpect(jsonPath("$.content[2].type").value("SERVICE"))
                .andExpect(jsonPath("$.content[2].inStock").value(true))
                .andExpect(jsonPath("$.content[2].images").isEmpty());
    }

    @Test
    void paginatesArticlesRatherThanImageRowsAndPreservesTotalsForAnEmptyPage() throws Exception {
        mvc.perform(get("/api/products").param("storeId", active.getId().toString())
                        .param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Bread"))
                .andExpect(jsonPath("$.content[0].images.length()").value(3))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3));
        mvc.perform(get("/api/products").param("storeId", active.getId().toString())
                        .param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Cake"));
        mvc.perform(get("/api/products").param("storeId", active.getId().toString())
                        .param("page", "3").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(3));
        mvc.perform(get("/api/products").param("storeId", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void supportsTheMaximumPageSizeWithoutInMemoryPagination() throws Exception {
        for (int i = 0; i < 98; i++) {
            article(active, "Extra " + i, ArticleType.SERVICE, true, null);
        }
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get("/api/products").param("storeId", active.getId().toString()).param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(100))
                .andExpect(jsonPath("$.totalElements").value(101));
        mvc.perform(get("/api/products").param("storeId", active.getId().toString())
                        .param("page", "1").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(101));
    }

    @Test
    void rejectsInvalidPaginationAndStoreIds() throws Exception {
        for (String[] invalid : new String[][] {
                {"page", "-1"}, {"page", "abc"}, {"page", "2147483648"},
                {"page", "2147483647"}, {"size", "0"}, {"size", "-1"},
                {"size", "101"}, {"size", "1.5"}, {"size", "abc"}, {"storeId", "not-a-uuid"}
        }) {
            mvc.perform(get("/api/products").param(invalid[0], invalid[1]))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void keepsTheSqlCountConstantThroughHttpIncludingImageSerialization() throws Exception {
        article(active, "Extra", ArticleType.SERVICE, true, null);
        entityManager.flush();
        entityManager.clear();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean previouslyEnabled = statistics.isStatisticsEnabled();
        try {
            statistics.setStatisticsEnabled(true);
            statistics.clear();
            mvc.perform(get("/api/products").param("storeId", active.getId().toString()).param("size", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].images.length()").value(3));
            long oneArticle = statistics.getPrepareStatementCount();
            entityManager.clear();
            statistics.clear();
            mvc.perform(get("/api/products").param("storeId", active.getId().toString()).param("size", "3"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(3));
            assertThat(oneArticle).isEqualTo(3);
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(oneArticle);
        } finally {
            statistics.setStatisticsEnabled(previouslyEnabled);
        }
    }

    @Test
    void documentsThePublicEndpointAndImageContractInOpenApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/products'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/products'].get.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/products'].get.parameters[*].name",
                        hasItems("storeId", "page", "size")))
                .andExpect(jsonPath("$.components.schemas.CatalogArticle.properties.images.type").value("array"))
                .andExpect(jsonPath("$.components.schemas.CatalogArticle.properties.priceCents.type").value("integer"))
                .andExpect(jsonPath("$.paths['/api/products'].get.security").doesNotExist());
    }

    private Store store(String name, StoreStatus status) {
        Store store = new Store(UUID.randomUUID(), name, "Address", status, 30);
        entityManager.persist(store);
        return store;
    }

    private Article article(Store store, String name, ArticleType type, boolean published, Integer quantity) {
        Article article = new Article(store.getId(), name, 125L, type);
        article.setDescription("Description");
        article.setPublished(published);
        entityManager.persist(article);
        if (quantity != null) {
            Stock stock = new Stock(article.getId());
            stock.setAvailableQuantity(quantity);
            entityManager.persist(stock);
        }
        return article;
    }

    private ArticleImage image(Article article) {
        ArticleImage image = new ArticleImage(article.getId(), UUID.randomUUID() + ".png", "image/png", 100);
        entityManager.persist(image);
        return image;
    }
}
