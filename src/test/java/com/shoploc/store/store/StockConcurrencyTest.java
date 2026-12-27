package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StoreRepository;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.controller.ApiExceptionHandler;
import com.shoploc.store.service.StockService;
import com.shoploc.store.exception.StockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class StockConcurrencyTest {

    @Autowired StockService service;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockRepository stocks;

    @Test
    void parallelReservationsNeverOversell() throws Exception {
        UUID storeId = stores.saveAndFlush(new Store(UUID.randomUUID(), "Busy shop", "Address", StoreStatus.ACTIVE, 30)).getId();
        UUID articleId = articles.saveAndFlush(new Article(storeId, "Popular", 100L, ArticleType.PRODUCT)).getId();
        Stock stock = new Stock(articleId);
        stock.setAvailableQuantity(10);
        stocks.saveAndFlush(stock);

        int orders = 10;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(orders);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < orders; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    service.reserve(storeId, articleId, UUID.randomUUID(), 3);
                    return true;
                } catch (OptimisticLockingFailureException | StockException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> result : results) {
            succeeded += result.get() ? 1 : 0;
        }
        pool.shutdown();

        var after = service.get(storeId, articleId);
        assertThat(succeeded).isBetween(1, 3);
        assertThat(after.reservedQuantity()).isEqualTo(succeeded * 3);
        assertThat(after.availableQuantity()).isEqualTo(10 - succeeded * 3);
    }

    @Test
    void concurrentUpdateIsReportedAs409() {
        var problem = new ApiExceptionHandler.StockConflicts()
                .handleStaleStock(new OptimisticLockingFailureException("row was updated"));
        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getProperties()).containsEntry("code", "STALE_STOCK_VERSION");
    }
}
