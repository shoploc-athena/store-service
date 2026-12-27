package com.shoploc.store.service;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.ReservationStatus;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StockReservationRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import com.shoploc.store.exception.StockException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;

/** Without a database: a version conflict makes the whole call start again from a fresh read. */
class OrderReservationRetryTest {

    private final ArticleRepository articles = mock(ArticleRepository.class);
    private final StockRepository stocks = mock(StockRepository.class);
    private final StockReservationRepository reservations = mock(StockReservationRepository.class);
    private final OrderReservationService service = new OrderReservationService(articles, stocks, reservations,
            mock(PlatformTransactionManager.class));

    private final UUID articleId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final List<OrderReservationService.Line> lines = List.of(new OrderReservationService.Line(articleId, 1));

    @BeforeEach
    void setUp() {
        Article article = mock(Article.class);
        when(article.getId()).thenReturn(articleId);
        when(article.getType()).thenReturn(ArticleType.PRODUCT);
        when(articles.findAllById(List.of(articleId))).thenReturn(List.of(article));
        // A fresh stock row on every read, like a new transaction would see it
        when(stocks.findAllById(List.of(articleId))).thenAnswer(call -> List.of(stock(3)));
        when(reservations.findByOrderId(orderId)).thenReturn(List.of());
        when(reservations.saveAllAndFlush(anyList())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void versionConflictIsRetriedFromAFreshRead() {
        when(stocks.saveAndFlush(any(Stock.class)))
                .thenThrow(new OptimisticLockingFailureException("stock changed"))
                .thenAnswer(call -> call.getArgument(0));

        var result = service.reserve(orderId, lines);

        assertThat(result.created()).isTrue();
        assertThat(result.reservations().reservations()).singleElement()
                .satisfies(r -> assertThat(r.status()).isEqualTo(ReservationStatus.RESERVED));
        verify(reservations, times(2)).findByOrderId(orderId);
    }

    @Test
    void persistentConflictIsReportedAfterTheLastAttempt() {
        when(stocks.saveAndFlush(any(Stock.class))).thenThrow(new OptimisticLockingFailureException("stock changed"));

        assertThatThrownBy(() -> service.reserve(orderId, lines))
                .isInstanceOf(OptimisticLockingFailureException.class);
        verify(stocks, times(OrderReservationService.MAX_ATTEMPTS)).saveAndFlush(any(Stock.class));
        verify(reservations, times(0)).saveAllAndFlush(anyList());
    }

    @Test
    void businessErrorsAreNotRetried() {
        var tooMuch = List.of(new OrderReservationService.Line(articleId, 4));

        assertThatThrownBy(() -> service.reserve(orderId, tooMuch))
                .isInstanceOfSatisfying(StockException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INSUFFICIENT_STOCK"));
        verify(reservations, times(1)).findByOrderId(orderId);
    }

    @Test
    void nonPositiveQuantityIsRefusedBeforeAnyRead() {
        var zero = List.of(new OrderReservationService.Line(articleId, 0));

        assertThatThrownBy(() -> service.reserve(orderId, zero))
                .isInstanceOfSatisfying(StockException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
        verify(reservations, times(0)).findByOrderId(orderId);
    }

    private Stock stock(int available) {
        Stock stock = new Stock(articleId);
        stock.setAvailableQuantity(available);
        return stock;
    }
}
