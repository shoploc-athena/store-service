package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.StockReservation;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StockReservationRepository;
import com.shoploc.store.repository.StoreRepository;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.exception.StockException;
import com.shoploc.store.service.OrderReservationService;
import com.shoploc.store.service.OrderReservationService.Line;
import com.shoploc.store.service.OrderReservationService.Result;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Calls at the same moment, on PostgreSQL:
 * several orders reserve the last item (optimistic locking on the stock version),
 * and two calls for the same order cross each other (lock per order).
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class OrderReservationConcurrencyTest {

    @Autowired OrderReservationService service;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockRepository stocks;
    @Autowired StockReservationRepository reservations;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void onlyOneOfTwoSimultaneousOrdersGetsTheLastItem() throws Exception {
        assertOnlyOneOrderGetsTheLastItem(2);
    }

    @Test
    void onlyOneOfManySimultaneousOrdersGetsTheLastItem() throws Exception {
        assertOnlyOneOrderGetsTheLastItem(8);
    }

    @Test
    void twoDifferentCallsForTheSameOrderCannotBothSucceed() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID bread = product(5);
        UUID cake = product(5);

        Outcome[] outcomes = crossCalls(orderId, List.of(new Line(bread, 1)), List.of(new Line(cake, 1)));

        assertThat(outcomes[0].result().created()).isTrue();
        assertThat(outcomes[1].code()).isEqualTo("RESERVATION_MISMATCH");
        assertThat(reservations.findByOrderId(orderId)).extracting(StockReservation::getArticleId)
                .containsExactly(bread);
        assertThat(stocks.findById(cake).orElseThrow().getAvailableQuantity()).isEqualTo(5);
    }

    @Test
    void twoIdenticalCallsForTheLastItemBothSucceed() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID lastOne = product(1);
        List<Line> lines = List.of(new Line(lastOne, 1));

        Outcome[] outcomes = crossCalls(orderId, lines, lines);

        assertThat(outcomes[0].result().created()).isTrue();
        assertThat(outcomes[1].code()).isNull();
        assertThat(outcomes[1].result().created()).isFalse();
        assertThat(outcomes[1].result().reservations()).isEqualTo(outcomes[0].result().reservations());
        Stock after = stocks.findById(lastOne).orElseThrow();
        assertThat(after.getAvailableQuantity()).isZero();
        assertThat(after.getReservedQuantity()).isEqualTo(1);
        assertThat(reservations.findByOrderId(orderId)).hasSize(1);
    }

    /**
     * Forces the worst order of events for two calls on the same order: the first call reads the reservations
     * of the order, then waits up to 1 s for the second call to read them too, before it writes and commits.
     * The second call only goes on once the first one is committed. Without a lock per order, both calls read
     * "no reservation"; with it, the second call cannot read before the first one is committed.
     */
    private Outcome[] crossCalls(UUID orderId, List<Line> first, List<Line> second) throws Exception {
        CountDownLatch firstHasRead = new CountDownLatch(1);
        CountDownLatch secondHasRead = new CountDownLatch(1);
        CountDownLatch firstDone = new CountDownLatch(1);
        OrderReservationService firstService = pausingAfterRead(orderId, () -> {
            firstHasRead.countDown();
            secondHasRead.await(1, SECONDS);
        });
        OrderReservationService secondService = pausingAfterRead(orderId, () -> {
            secondHasRead.countDown();
            firstDone.await(10, SECONDS);
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Outcome> firstCall = pool.submit(() -> {
                try {
                    return reserve(firstService, orderId, first);
                } finally {
                    firstDone.countDown();
                }
            });
            assertThat(firstHasRead.await(10, SECONDS)).isTrue();
            Future<Outcome> secondCall = pool.submit(() -> reserve(secondService, orderId, second));
            return new Outcome[] {firstCall.get(20, SECONDS), secondCall.get(20, SECONDS)};
        } finally {
            pool.shutdownNow();
        }
    }

    /** The real service, except that it runs {@code afterRead} each time it has read the reservations of the order. */
    private OrderReservationService pausingAfterRead(UUID orderId, Pause afterRead) {
        StockReservationRepository pausing = mock(StockReservationRepository.class, delegatesTo(reservations));
        doAnswer(call -> {
            List<StockReservation> found = reservations.findByOrderId(orderId);
            afterRead.run();
            return found;
        }).when(pausing).findByOrderId(orderId);
        return new OrderReservationService(articles, stocks, pausing, transactionManager);
    }

    private static Outcome reserve(OrderReservationService reservationService, UUID orderId, List<Line> lines) {
        try {
            return new Outcome(reservationService.reserve(orderId, lines), null);
        } catch (StockException e) {
            return new Outcome(null, e.getCode());
        }
    }

    private UUID product(int available) {
        UUID storeId = stores.saveAndFlush(new Store(UUID.randomUUID(), "Concurrency shop", "Address",
                StoreStatus.ACTIVE, 30)).getId();
        UUID articleId = articles.saveAndFlush(new Article(storeId, "Product", 100L, ArticleType.PRODUCT)).getId();
        Stock stock = new Stock(articleId);
        stock.setAvailableQuantity(available);
        stocks.saveAndFlush(stock);
        return articleId;
    }

    private record Outcome(Result result, String code) {
    }

    @FunctionalInterface
    private interface Pause {
        void run() throws InterruptedException;
    }

    private void assertOnlyOneOrderGetsTheLastItem(int orders) throws Exception {
        UUID articleId = product(1);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(orders);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < orders; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    service.reserve(UUID.randomUUID(), List.of(new Line(articleId, 1)));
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
