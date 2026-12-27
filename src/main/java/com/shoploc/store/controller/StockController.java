package com.shoploc.store.controller;

import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.shoploc.store.service.StockService;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/stores/{storeId}/articles/{articleId}/stock")
@Tag(name = "Stock", description = "Product stock and reservations")
public class StockController {
    private final StockService service;

    public StockController(StockService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Get the stock of a product", responses = {
            @ApiResponse(responseCode = "200", description = "Stock"),
            @ApiResponse(responseCode = "409", description = "Article is a service"),
            @ApiResponse(responseCode = "404", description = "Article not found in this store")})
    public StockService.StockResponse get(@PathVariable UUID storeId, @PathVariable UUID articleId) {
        return service.get(storeId, articleId);
    }

    @PutMapping
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Set the available quantity (store owner)", responses = {
            @ApiResponse(responseCode = "200", description = "Stock updated"),
            @ApiResponse(responseCode = "400", description = "Invalid quantity or version"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Not the owner"),
            @ApiResponse(responseCode = "404", description = "Store or article not found"),
            @ApiResponse(responseCode = "409", description = "Stale stock version or article is a service")})
    public StockService.StockResponse update(@PathVariable UUID storeId, @PathVariable UUID articleId,
            @AuthenticationPrincipal Jwt jwt, @RequestBody UpdateStock request) {
        return service.update(storeId, articleId, jwt, integer(request.availableQuantity(), "availableQuantity"),
                integer(request.version(), "version"));
    }

    @PostMapping("/reservations")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Reserve a quantity for an order (order-service only, idempotent per order)", responses = {
            @ApiResponse(responseCode = "200", description = "Reservation (new or existing)"),
            @ApiResponse(responseCode = "400", description = "Invalid quantity"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Caller is not order-service"),
            @ApiResponse(responseCode = "404", description = "Article not found in this store"),
            @ApiResponse(responseCode = "409", description = "Insufficient stock, concurrent update, other quantity or service article")})
    public StockService.ReservationResponse reserve(@PathVariable UUID storeId, @PathVariable UUID articleId,
            @RequestBody Reserve request) {
        if (request.orderId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "orderId is required");
        }
        return service.reserve(storeId, articleId, request.orderId(), integer(request.quantity(), "quantity"));
    }

    @PostMapping("/reservations/{reservationId}/consume")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Consume a reservation at pick-up (order-service only, idempotent)", responses = {
            @ApiResponse(responseCode = "200", description = "Reservation consumed"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Caller is not order-service"),
            @ApiResponse(responseCode = "404", description = "Article or reservation not found"),
            @ApiResponse(responseCode = "409", description = "Reservation already released")})
    public StockService.ReservationResponse consume(@PathVariable UUID storeId, @PathVariable UUID articleId,
            @PathVariable UUID reservationId) {
        return service.consume(storeId, articleId, reservationId);
    }

    @PostMapping("/reservations/{reservationId}/release")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Release a reservation when the order is cancelled (order-service only, idempotent)", responses = {
            @ApiResponse(responseCode = "200", description = "Reservation released"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Caller is not order-service"),
            @ApiResponse(responseCode = "404", description = "Article or reservation not found"),
            @ApiResponse(responseCode = "409", description = "Reservation already consumed")})
    public StockService.ReservationResponse release(@PathVariable UUID storeId, @PathVariable UUID articleId,
            @PathVariable UUID reservationId) {
        return service.release(storeId, articleId, reservationId);
    }

    /** Only checks the JSON type; the allowed range is checked by the service (same rules for the ERP sync). */
    private static int integer(JsonNode value, String field) {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " must be an integer");
        }
        return value.intValue();
    }

    public record UpdateStock(
            @Schema(type = "integer", minimum = "0", requiredMode = Schema.RequiredMode.REQUIRED) JsonNode availableQuantity,
            @Schema(type = "integer", minimum = "0", requiredMode = Schema.RequiredMode.REQUIRED) JsonNode version) {
    }

    public record Reserve(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID orderId,
            @Schema(type = "integer", minimum = "1", requiredMode = Schema.RequiredMode.REQUIRED) JsonNode quantity) {
    }
}
