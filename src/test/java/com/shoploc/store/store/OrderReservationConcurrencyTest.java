package com.shoploc.store.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.exception.StockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Several orders reserve the last item at the same moment (optimistic locking on the stock version). */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OrderReservationConcurrencyTest {

    @Autowired OrderReservationService service;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockRepository stocks;
    @Autowired StockReservationRepository reservations;

    @Test
    void onlyOneOfTwoSimultaneousOrdersGetsTheLastItem() throws Exception {
        assertOnlyOneOrderGetsTheLastItem(2);
    }

    @Test
    void onlyOneOfManySimultaneousOrdersGetsTheLastItem() throws Exception {
        assertOnlyOneOrderGetsTheLastItem(8);
    }

    private void assertOnlyOneOrderGetsTheLastItem(int orders) throws Exception {
        UUID storeId = stores.saveAndFlush(new Store(UUID.randomUUID(), "Last item shop", "Address",
                StoreStatus.ACTIVE, 30)).getId();
        UUID articleId = articles.saveAndFlush(new Article(storeId, "Last one", 100L, ArticleType.PRODUCT)).getId();
        Stock stock = new Stock(articleId);
        stock.setAvailableQuantity(1);
        stocks.saveAndFlush(stock);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(orders);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < orders; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    service.reserve(UUID.randomUUID(), List.of(new OrderReservationService.Line(articleId, 1)));
                    return "RESERVED";
                } catch (StockException e) {
                    return e.getCode();
                }
            }));
        }
        start.countDown();
        List<String> outcomes = new ArrayList<>();
        for (Future<String> result : results) {
            outcomes.add(result.get());
        }
        pool.shutdown();

        assertThat(outcomes).filteredOn("RESERVED"::equals).hasSize(1);
        assertThat(outcomes).filteredOn(outcome -> !"RESERVED".equals(outcome))
                .containsOnly("INSUFFICIENT_STOCK");
        Stock after = stocks.findById(articleId).orElseThrow();
        assertThat(after.getAvailableQuantity()).isZero();
        assertThat(after.getReservedQuantity()).isEqualTo(1);
        assertThat(reservations.findAll()).filteredOn(r -> r.getArticleId().equals(articleId)).hasSize(1);
    }
}
