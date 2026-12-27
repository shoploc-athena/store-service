package com.shoploc.store.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import com.shoploc.store.exception.StockException;
import com.shoploc.store.exception.StockException.Shortage;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.ReservationStatus;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.StockReservation;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StockReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stock reservations of a whole order, called by order-service (POST /internal/stock-reservations).
 * <ul>
 * <li>All the lines are reserved or none: one transaction, and every check is done before the first write.</li>
 * <li>Replaying the same call returns the existing reservations and does not touch the stock again.</li>
 * <li>Calls for the same order are handled one after the other: each transaction starts with a lock on the
 * order id. Without it, two calls could both read "no reservation yet": two different calls would both
 * succeed, and a replay could see the stock its twin just took and answer INSUFFICIENT_STOCK.</li>
 * <li>Reserving moves the quantity from available to reserved, so available = stock - RESERVED quantities,
 * never negative. Releasing moves it back.</li>
 * <li>Two orders writing the same stock at the same time: the @Version of Stock makes the second write fail
 * instead of overselling. The whole call is then tried again from a fresh read, so the loser gets either
 * its reservation or 409 INSUFFICIENT_STOCK, never a partial result.</li>
 * </ul>
 */
@Service
public class OrderReservationService {

    static final int MAX_ATTEMPTS = 5;
    private static final Logger LOG = LoggerFactory.getLogger(OrderReservationService.class);
    private static final Comparator<StockReservation> BY_ARTICLE = Comparator.comparing(StockReservation::getArticleId);

    private final ArticleRepository articles;
    private final StockRepository stocks;
    private final StockReservationRepository reservations;
    private final TransactionTemplate transactions;

    public OrderReservationService(ArticleRepository articles, StockRepository stocks,
                                   StockReservationRepository reservations,
                                   PlatformTransactionManager transactionManager) {
        this.articles = articles;
        this.stocks = stocks;
        this.reservations = reservations;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Reserves every line of the order. {@code created} is false when the same call was already done. */
    public Result reserve(UUID orderId, List<Line> lines) {
        List<Line> sorted = checkLines(lines);
        return withRetry(() -> reserveOnce(orderId, sorted));
    }

    /** Puts the RESERVED quantities of the order back on sale. Without effect if they are already RELEASED. */
    public OrderReservations release(UUID orderId) {
        return withRetry(() -> releaseOnce(orderId));
    }

    private Result reserveOnce(UUID orderId, List<Line> lines) {
        reservations.lockOrder(orderId);
        List<StockReservation> existing = reservations.findByOrderId(orderId);
        if (!existing.isEmpty()) {
            Map<UUID, Integer> reserved = existing.stream()
                    .collect(Collectors.toMap(StockReservation::getArticleId, StockReservation::getQuantity));
            Map<UUID, Integer> requested = lines.stream().collect(Collectors.toMap(Line::articleId, Line::quantity));
            if (!reserved.equals(requested)) {
                throw StockException.orderMismatch(orderId);
            }
            return new Result(false, response(orderId, existing));
        }

        Map<UUID, Stock> stockByArticle = productStocks(lines);
        List<Shortage> shortages = lines.stream()
                .filter(line -> stockByArticle.get(line.articleId()).getAvailableQuantity() < line.quantity())
                .map(line -> new Shortage(line.articleId(), line.quantity(),
                        stockByArticle.get(line.articleId()).getAvailableQuantity()))
                .toList();
        if (!shortages.isEmpty()) {
            throw StockException.insufficientForOrder(shortages);
        }

        // Lines are sorted by article: every order locks the stock rows in the same order (no deadlock).
        List<StockReservation> created = new ArrayList<>();
        for (Line line : lines) {
            Stock stock = stockByArticle.get(line.articleId());
            stock.setAvailableQuantity(stock.getAvailableQuantity() - line.quantity());
            stock.setReservedQuantity(stock.getReservedQuantity() + line.quantity());
            stocks.saveAndFlush(stock);
            created.add(new StockReservation(orderId, line.articleId(), line.quantity(), ReservationStatus.RESERVED));
        }
        List<StockReservation> saved = reservations.saveAllAndFlush(created);
        LOG.info("Stock reserved for order {} ({} article(s))", orderId, saved.size());
        return new Result(true, response(orderId, saved));
    }

    private OrderReservations releaseOnce(UUID orderId) {
        reservations.lockOrder(orderId);
        List<StockReservation> list = new ArrayList<>(reservations.findByOrderId(orderId));
        if (list.isEmpty()) {
            throw StockException.orderReservationsNotFound(orderId);
        }
        if (list.stream().anyMatch(reservation -> reservation.getStatus() == ReservationStatus.CONSUMED)) {
            throw StockException.invalidTransition(ReservationStatus.CONSUMED.name(), ReservationStatus.RELEASED.name());
        }
        list.sort(BY_ARTICLE);
        int released = 0;
        for (StockReservation reservation : list) {
            if (reservation.getStatus() != ReservationStatus.RESERVED) {
                continue;
            }
            Stock stock = stocks.findById(reservation.getArticleId())
                    .orElseThrow(() -> new IllegalStateException("Product has no stock: " + reservation.getArticleId()));
            stock.setReservedQuantity(stock.getReservedQuantity() - reservation.getQuantity());
            stock.setAvailableQuantity(stock.getAvailableQuantity() + reservation.getQuantity());
            stocks.saveAndFlush(stock);
            reservation.setStatus(ReservationStatus.RELEASED);
            released++;
        }
        if (released > 0) {
            reservations.saveAllAndFlush(list);
            LOG.info("Stock released for order {} ({} article(s))", orderId, released);
        }
        return response(orderId, list);
    }

    /** Every article must exist and be a product with a stock row. */
    private Map<UUID, Stock> productStocks(List<Line> lines) {
        List<UUID> ids = lines.stream().map(Line::articleId).toList();
        Map<UUID, Article> found = articles.findAllById(ids).stream()
                .collect(Collectors.toMap(Article::getId, Function.identity()));
        List<UUID> unknown = ids.stream().filter(id -> !found.containsKey(id)).toList();
        if (!unknown.isEmpty()) {
            throw StockException.articlesNotFound(unknown);
        }
        List<UUID> services = ids.stream().filter(id -> found.get(id).getType() != ArticleType.PRODUCT).toList();
        if (!services.isEmpty()) {
            throw StockException.notProducts(services);
        }
        Map<UUID, Stock> stockByArticle = stocks.findAllById(ids).stream()
                .collect(Collectors.toMap(Stock::getArticleId, Function.identity()));
        for (UUID id : ids) {
            if (!stockByArticle.containsKey(id)) {
                throw new IllegalStateException("Product has no stock: " + id);
            }
        }
        return stockByArticle;
    }

    /** Positive quantities, each article once. Returns the lines sorted by article. */
    private static List<Line> checkLines(List<Line> lines) {
        Set<UUID> seen = new HashSet<>();
        List<UUID> duplicates = new ArrayList<>();
        for (Line line : lines) {
            if (line.quantity() <= 0) {
                throw StockException.invalidQuantity("quantity must be positive");
            }
            if (!seen.add(line.articleId()) && !duplicates.contains(line.articleId())) {
                duplicates.add(line.articleId());
            }
        }
        if (!duplicates.isEmpty()) {
            throw StockException.duplicateArticles(duplicates);
        }
        return lines.stream().sorted(Comparator.comparing(Line::articleId)).toList();
    }

    /**
     * Runs the work in its own transaction and starts again from a fresh read when another transaction
     * changed the same stock (version conflict) or created the same reservation at the same time.
     */
    private <T> T withRetry(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transactions.execute(status -> work.get());
            } catch (ConcurrencyFailureException | DataIntegrityViolationException conflict) {
                if (attempt >= MAX_ATTEMPTS || !pause(attempt)) {
                    throw conflict;
                }
                LOG.debug("Concurrent stock change, attempt {} of {}", attempt + 1, MAX_ATTEMPTS);
            }
        }
    }

    private static boolean pause(int attempt) {
        try {
            Thread.sleep(10L * attempt);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static OrderReservations response(UUID orderId, List<StockReservation> list) {
        return new OrderReservations(orderId, list.stream().sorted(BY_ARTICLE)
                .map(r -> new Reservation(r.getId(), r.getArticleId(), r.getQuantity(), r.getStatus()))
                .toList());
    }

    public record Line(UUID articleId, int quantity) {
    }

    public record Result(boolean created, OrderReservations reservations) {
    }

    public record OrderReservations(UUID orderId, List<Reservation> reservations) {
    }

    public record Reservation(UUID id, UUID articleId, int quantity, ReservationStatus status) {
    }
}
