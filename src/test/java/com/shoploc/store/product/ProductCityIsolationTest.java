package com.shoploc.store.product;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.shoploc.store.CityDatabases;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.repository.ArticleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import java.util.UUID;

class ProductCityIsolationTest {

    @Test
    void articleSavedInOneCityIsNotVisibleInAnotherCity() {
        CityDatabases.create("lille");
        CityDatabases.create("paris");

        try (ConfigurableApplicationContext lille = CityDatabases.startApplication("lille");
             ConfigurableApplicationContext paris = CityDatabases.startApplication("paris")) {

            ArticleRepository lilleRepository = lille.getBean(ArticleRepository.class);
            ArticleRepository parisRepository = paris.getBean(ArticleRepository.class);

            long lilleBefore = lilleRepository.count();
            long parisBefore = parisRepository.count();

            UUID storeId = UUID.randomUUID();
            Article article = new Article(storeId, "Lille only article", 1000L, ArticleType.PRODUCT);
            lilleRepository.save(article);

            assertEquals(lilleBefore + 1, lilleRepository.count());
            assertEquals(parisBefore, parisRepository.count());
        }
    }
}