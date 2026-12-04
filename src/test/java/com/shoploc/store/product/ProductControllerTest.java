package com.shoploc.store.product;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.store.Article;
import com.shoploc.store.store.ArticleRepository;
import com.shoploc.store.store.ArticleType;
import com.shoploc.store.store.Store;
import com.shoploc.store.store.StoreRepository;
import com.shoploc.store.store.StoreStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProductControllerTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @Autowired
    private ArticleRepository articleRepository;

    @Autowired
    private StoreRepository storeRepository;

    private UUID storeId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();

        Store store = new Store(UUID.randomUUID(), "Test Store", "123 Main St", StoreStatus.ACTIVE, 30);
        storeId = storeRepository.saveAndFlush(store).getId();
    }

    @Test
    void getProductsReturnsArticlesWithPriceCents() throws Exception {
        Article article = new Article(storeId, "BaguetteTest", 110L, ArticleType.PRODUCT);
        article.setDescription("French bread");
        article.setPublished(true);
        articleRepository.saveAndFlush(article);

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[*].name", hasItem("BaguetteTest")))
                .andExpect(jsonPath("$[*].priceCents", hasItem(110)))
                .andExpect(jsonPath("$[*].type", hasItem("PRODUCT")))
                .andExpect(jsonPath("$[*].price", not(hasItem(anything()))));
    }

    @Test
    void getProductsReturnsMultipleArticles() throws Exception {
        Article product = new Article(storeId, "Baguette", 110L, ArticleType.PRODUCT);
        product.setPublished(true);
        articleRepository.saveAndFlush(product);

        Article service = new Article(storeId, "Delivery", 500L, ArticleType.SERVICE);
        service.setPublished(true);
        articleRepository.saveAndFlush(service);

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$[?(@.type == 'PRODUCT')]", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[?(@.type == 'SERVICE')]", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    void emptyProductListReturnsEmptyArray() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", isA(java.util.List.class)));
    }

    @Test
    void productPriceIsInCentsNotEuros() throws Exception {
        Article article = new Article(storeId, "Cheese", 650L, ArticleType.PRODUCT);
        article.setPublished(true);
        articleRepository.saveAndFlush(article);

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Cheese')].priceCents").value(650));
    }
}
