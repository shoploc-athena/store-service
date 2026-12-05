package com.shoploc.store.exception;

import java.util.UUID;
import org.springframework.http.HttpStatus;

/** An error about stock or reservations. The HTTP status and the code are chosen by the static methods. */
public class StockException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    private StockException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /** 409: not enough available stock to reserve (prevents overselling). */
    public static StockException insufficient(int available, int requested) {
        return new StockException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                "Only " + available + " available, " + requested + " requested");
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
        return new StockException(HttpStatus.CONFLICT, "RESERVATION_MISMATCH",
                "This order already reserved this article with another quantity");
    }

    /** 404: no such reservation for this article. */
    public static StockException reservationNotFound(UUID reservationId) {
        return new StockException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND",
                "Reservation not found: " + reservationId);
    }

    /** 400: a quantity outside the allowed range. */
    public static StockException invalidQuantity(String message) {
        return new StockException(HttpStatus.BAD_REQUEST, "INVALID_QUANTITY", message);
    }

    /** 400: services have no stock. */
    public static StockException notAProduct(UUID articleId) {
        return new StockException(HttpStatus.BAD_REQUEST, "NOT_A_PRODUCT",
                "Article " + articleId + " is a service and has no stock");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
