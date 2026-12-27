package com.shoploc.store.service;

import java.util.UUID;
import com.shoploc.store.exception.ArticleNotFoundException;
import com.shoploc.store.exception.StockException;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.ReservationStatus;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.StockReservation;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StockReservationRepository;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock rules (RG-11, RG-14):
 * available = can still be ordered, reserved = held for orders not yet picked up.
 * reserve: available -> reserved. release (cancel): reserved -> available. consume (pick-up): reserved -> gone.
 * Concurrent writes are detected by the @Version of Stock (409, never a silent overwrite).
 */
@Service
public class StockService {
    private final StoreOwnershipChecker ownership;
    private final ArticleRepository articles;
    private final StockRepository stocks;
    private final StockReservationRepository reservations;

    public StockService(StoreOwnershipChecker ownership, ArticleRepository articles, StockRepository stocks,
                        StockReservationRepository reservations) {
        this.ownership = ownership;
        this.articles = articles;
        this.stocks = stocks;
        this.reservations = reservations;
    }

    @Transactional(readOnly = true)
    public StockResponse get(UUID storeId, UUID articleId) {
        return response(productStock(storeId, articleId));
    }

    /** Manual update by the owner. The ERP sync must call this same method so it gets the same checks. */
    @Transactional
    public StockResponse update(UUID storeId, UUID articleId, Jwt jwt, int availableQuantity, int version) {
        ownership.requireOwnedStore(storeId, jwt);
        if (availableQuantity < 0) {
            throw StockException.invalidQuantity("availableQuantity must not be negative");
        }
        Stock stock = productStock(storeId, articleId);
        if (stock.getVersion() != version) {
            throw StockException.staleVersion();
        }
        stock.setAvailableQuantity(availableQuantity);
        return response(stocks.saveAndFlush(stock));
    }

    /** Idempotent: calling again with the same order and quantity returns the existing reservation. */
    @Transactional
    public ReservationResponse reserve(UUID storeId, UUID articleId, UUID orderId, int quantity) {
        if (quantity <= 0) {
            throw StockException.invalidQuantity("quantity must be positive");
        }
        Stock stock = productStock(storeId, articleId);
        var existing = reservations.findByOrderIdAndArticleId(orderId, articleId);
        if (existing.isPresent()) {
            if (existing.get().getQuantity() != quantity) {
                throw StockException.reservationMismatch();
            }
            return response(existing.get());
        }
        if (stock.getAvailableQuantity() < quantity) {
            throw StockException.insufficient(stock.getAvailableQuantity(), quantity);
        }
        stock.setAvailableQuantity(stock.getAvailableQuantity() - quantity);
        stock.setReservedQuantity(stock.getReservedQuantity() + quantity);
        stocks.saveAndFlush(stock);
        return response(reservations.saveAndFlush(
                new StockReservation(orderId, articleId, quantity, ReservationStatus.RESERVED)));
    }

    /** Pick-up: the goods leave the shop. Available was already decreased at reservation time. */
    @Transactional
    public ReservationResponse consume(UUID storeId, UUID articleId, UUID reservationId) {
        return close(storeId, articleId, reservationId, ReservationStatus.CONSUMED);
    }

    /** Cancellation: the quantity goes back to available. */
    @Transactional
    public ReservationResponse release(UUID storeId, UUID articleId, UUID reservationId) {
        return close(storeId, articleId, reservationId, ReservationStatus.RELEASED);
    }

    private ReservationResponse close(UUID storeId, UUID articleId, UUID reservationId, ReservationStatus target) {
        Stock stock = productStock(storeId, articleId);
        StockReservation reservation = reservations.findByIdAndArticleId(reservationId, articleId)
                .orElseThrow(() -> StockException.reservationNotFound(reservationId));
        if (reservation.getStatus() == target) {
            return response(reservation);
        }
        if (reservation.getStatus() != ReservationStatus.RESERVED) {
            throw StockException.invalidTransition(reservation.getStatus().name(), target.name());
        }
        stock.setReservedQuantity(stock.getReservedQuantity() - reservation.getQuantity());
        if (target == ReservationStatus.RELEASED) {
            stock.setAvailableQuantity(stock.getAvailableQuantity() + reservation.getQuantity());
        }
        stocks.saveAndFlush(stock);
        reservation.setStatus(target);
        return response(reservations.saveAndFlush(reservation));
    }

    private Stock productStock(UUID storeId, UUID articleId) {
        Article article = articles.findByIdAndStoreId(articleId, storeId)
                .orElseThrow(() -> new ArticleNotFoundException(articleId));
        if (article.getType() != ArticleType.PRODUCT) {
            throw StockException.notAProduct(articleId);
        }
        return stocks.findById(articleId)
                .orElseThrow(() -> new IllegalStateException("Product has no stock: " + articleId));
    }

    private static StockResponse response(Stock stock) {
        return new StockResponse(stock.getArticleId(), stock.getAvailableQuantity(), stock.getReservedQuantity(),
                stock.getAvailableQuantity() == 0, stock.getVersion());
    }

    private static ReservationResponse response(StockReservation reservation) {
        return new ReservationResponse(reservation.getId(), reservation.getOrderId(), reservation.getArticleId(),
                reservation.getQuantity(), reservation.getStatus());
    }

    public record StockResponse(UUID articleId, int availableQuantity, int reservedQuantity, boolean outOfStock,
                                int version) {
    }

    public record ReservationResponse(UUID id, UUID orderId, UUID articleId, int quantity, ReservationStatus status) {
    }
}
