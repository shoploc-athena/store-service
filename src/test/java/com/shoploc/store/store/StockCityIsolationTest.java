package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StockReservationRepository;
import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.service.StockService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import com.shoploc.store.CityDatabases;
import com.shoploc.store.exception.ArticleNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;

class StockCityIsolationTest {

    @Test
    void reservationInOneCityDoesNotExistInAnotherCity() {
        CityDatabases.create("roubaix");
        CityDatabases.create("lens");

        try (ConfigurableApplicationContext roubaix = CityDatabases.startApplication("roubaix");
             ConfigurableApplicationContext lens = CityDatabases.startApplication("lens")) {

            UUID storeId = roubaix.getBean(StoreRepository.class)
                    .saveAndFlush(new Store(UUID.randomUUID(), "Roubaix shop", "Address", StoreStatus.ACTIVE, 30)).getId();
            UUID articleId = roubaix.getBean(ArticleRepository.class)
                    .saveAndFlush(new Article(storeId, "Roubaix product", 100L, ArticleType.PRODUCT)).getId();
            Stock stock = new Stock(articleId);
            stock.setAvailableQuantity(5);
            roubaix.getBean(StockRepository.class).saveAndFlush(stock);

            roubaix.getBean(StockService.class).reserve(storeId, articleId, UUID.randomUUID(), 2);

            assertThat(roubaix.getBean(StockService.class).get(storeId, articleId).reservedQuantity()).isEqualTo(2);
            StockService lensStock = lens.getBean(StockService.class);
            assertThatThrownBy(() -> lensStock.get(storeId, articleId)).isInstanceOf(ArticleNotFoundException.class);
            assertThat(lens.getBean(StockReservationRepository.class).count()).isZero();
        }
    }
}
