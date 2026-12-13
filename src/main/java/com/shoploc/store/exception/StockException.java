package com.shoploc.store.exception;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * An error about stock or reservations. The HTTP status and the code are chosen by the static methods.
 * The properties are added to the ProblemDetail (for example the list of articles in error).
 */
public class StockException extends RuntimeException {

    private static final String ARTICLES = "articles";
    private static final String RESERVATION_MISMATCH = "RESERVATION_MISMATCH";
    private static final String NOT_A_PRODUCT = "NOT_A_PRODUCT";

    private final HttpStatus status;
    private final String code;
    private final transient Map<String, Object> properties;

    private StockException(HttpStatus status, String code, String message) {
        this(status, code, message, Map.of());
    }

    private StockException(HttpStatus status, String code, String message, Map<String, Object> properties) {
        super(message);
        this.status = status;
        this.code = code;
        this.properties = properties;
    }

    /** 409: not enough available stock to reserve (prevents overselling). */
    public static StockException insufficient(int available, int requested) {
        return new StockException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                "Only " + available + " available, " + requested + " requested");
    }

    /** 409: some lines of an order are out of stock or have too little stock. Nothing was reserved. */
    public static StockException insufficientForOrder(List<Shortage> shortages) {
        return new StockException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                "Not enough stock for " + shortages.size() + " article(s): nothing was reserved",
                Map.of(ARTICLES, shortages));
    }

    /** 409: the stock was changed by someone else (order, merchant or ERP) since it was read. */
    public static StockException staleVersion() {
        return new StockException(HttpStatus.CONFLICT, "STALE_STOCK_VERSION", "Stale stock version");
    }

    /** 409: the reservation is already in a final state that forbids this transition. */
    public static StockException invalidTransition(String from, String to) {
        return new StockException(HttpStatus.CONFLICT, "INVALID_RESERVATION_STATE",
                "Cannot change a " + from + " reservation to " + to);
    }

    /** 409: the same order already reserved this article with a different quantity. */
    public static StockException reservationMismatch() {
        return new StockException(HttpStatus.CONFLICT, RESERVATION_MISMATCH,
                "This order already reserved this article with another quantity");
    }

    /** 409: the order already has reservations, and they are not the lines sent now. */
    public static StockException orderMismatch(UUID orderId) {
        return new StockException(HttpStatus.CONFLICT, RESERVATION_MISMATCH,
                "Order " + orderId + " already has other reservations");
    }

    /** 404: no such reservation for this article. */
    public static StockException reservationNotFound(UUID reservationId) {
        return new StockException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND",
                "Reservation not found: " + reservationId);
    }

    /** 404: the order has no reservation. */
    public static StockException orderReservationsNotFound(UUID orderId) {
        return new StockException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND",
                "No reservation for order " + orderId);
    }

    /** 404: unknown articles in an order. */
    public static StockException articlesNotFound(List<UUID> articleIds) {
        return new StockException(HttpStatus.NOT_FOUND, "ARTICLE_NOT_FOUND",
                "Unknown article(s): nothing was reserved", Map.of(ARTICLES, refs(articleIds)));
    }

    /** 400: a quantity outside the allowed range. */
    public static StockException invalidQuantity(String message) {
        return new StockException(HttpStatus.BAD_REQUEST, "INVALID_QUANTITY", message);
    }

    /** 400: the same article appears on several lines of an order. */
    public static StockException duplicateArticles(List<UUID> articleIds) {
        return new StockException(HttpStatus.BAD_REQUEST, "DUPLICATE_ARTICLE",
                "Each article can appear only once in an order", Map.of(ARTICLES, refs(articleIds)));
    }

    /** 409: services have no stock. */
    public static StockException notAProduct(UUID articleId) {
        return new StockException(HttpStatus.CONFLICT, NOT_A_PRODUCT,
                "Article " + articleId + " is a service and has no stock");
    }

    /** 409: some lines of an order are services, which have no stock. Nothing was reserved. */
    public static StockException notProducts(List<UUID> articleIds) {
        return new StockException(HttpStatus.CONFLICT, NOT_A_PRODUCT,
                "Services have no stock: nothing was reserved", Map.of(ARTICLES, refs(articleIds)));
    }

    private static List<ArticleRef> refs(List<UUID> articleIds) {
        return articleIds.stream().map(ArticleRef::new).toList();
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Map<String, Object> getProperties() {
        return properties;
    }

    /** An article of the order that cannot be reserved: what was asked and what is still available. */
    public record Shortage(UUID articleId, int requested, int available) {
    }

    /** An article of the order that is in error. */
    public record ArticleRef(UUID articleId) {
    }
}
