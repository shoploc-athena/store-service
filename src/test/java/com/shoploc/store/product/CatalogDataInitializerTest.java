package com.shoploc.store.product;

import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StoreRepository;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class CatalogDataInitializerTest {

    @Autowired MockMvc mvc;
    @Autowired EntityManager entityManager;
    @Autowired StoreRepository storeRepository;
    @Autowired ArticleRepository articleRepository;

    @BeforeEach
    void setUp() {
        // Create a demo store
        UUID demoOwnerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Store demoStore = new Store(demoOwnerId, "Boulangerie du Coin", "123 Main Street", StoreStatus.ACTIVE, 30);
        entityManager.persist(demoStore);
        entityManager.flush();

        // Use the generated store ID for articles
        UUID demoStoreId = demoStore.getId();

        // Create demo articles like DataInitializer does
        Article baguette = new Article(demoStoreId, "Baguette", 110L, ArticleType.PRODUCT);
        baguette.setDescription("Traditional French baguette, baked every morning");
        baguette.setPublished(true);
        entityManager.persist(baguette);

        Stock baguetteStock = new Stock(baguette.getId());
        baguetteStock.setAvailableQuantity(50);
        entityManager.persist(baguetteStock);

        Article fromage = new Article(demoStoreId, "Fromage de chèvre", 650L, ArticleType.PRODUCT);
        fromage.setDescription("Fresh local goat cheese");
        fromage.setPublished(true);
        entityManager.persist(fromage);

        Stock fromageStock = new Stock(fromage.getId());
        fromageStock.setAvailableQuantity(30);
        entityManager.persist(fromageStock);

        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void catalogExposesPublishedDemoArticlesWithCorrectPrices() throws Exception {
        mvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", hasItems("Baguette", "Fromage de chèvre")))
                .andExpect(jsonPath("$.content[*].priceCents", hasItems(110, 650)));
    }

    @Test
    void catalogArticlesShowAsInStockWhenQuantityAvailable() throws Exception {
        mvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].inStock").value(true))
                .andExpect(jsonPath("$.content[1].inStock").value(true));
    }
}
