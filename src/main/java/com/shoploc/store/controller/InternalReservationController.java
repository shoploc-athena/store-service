package com.shoploc.store.controller;

import java.util.List;
import java.util.UUID;
import com.shoploc.store.security.InternalApiKeyFilter;
import com.shoploc.store.service.OrderReservationService;
import com.shoploc.store.service.OrderReservationService.OrderReservations;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock reservations of an order, for order-service only (internal key, see SecurityConfig).
 * Not exposed by the nginx gateway: only the services of the same network can call it.
 */
@RestController
@RequestMapping("/internal/stock-reservations")
@Tag(name = "Internal - stock reservations",
        description = "Called by order-service with the X-Internal-Api-Key header. Not exposed by the gateway.")
@SecurityRequirement(name = InternalApiKeyFilter.OPENAPI_SCHEME)
public class InternalReservationController {

    private static final String JSON = "application/json";
    private static final String PROBLEM = "application/problem+json";

    private final OrderReservationService service;

    public InternalReservationController(OrderReservationService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Reserve the stock of every line of an order (all or nothing, idempotent per order)",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Reserved: one RESERVED reservation per article",
                            content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderReservations.class))),
                    @ApiResponse(responseCode = "200",
                            description = "Same call already done: the existing reservations, stock unchanged",
                            content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderReservations.class))),
                    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR (missing orderId, no lines, "
                            + "quantity not strictly positive), INVALID_BODY or DUPLICATE_ARTICLE",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "401", description = "Missing or wrong internal key",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "ARTICLE_NOT_FOUND, unknown articles in `articles`",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "Nothing reserved. INSUFFICIENT_STOCK (articles out "
                            + "of stock or with too little stock in `articles`), NOT_A_PRODUCT, RESERVATION_MISMATCH "
                            + "(this order already reserved other lines) or STALE_STOCK_VERSION",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                                    examples = @ExampleObject(name = "INSUFFICIENT_STOCK", value = """
                                            {"type":"about:blank","title":"Conflict","status":409,
                                            "detail":"Not enough stock for 1 article(s): nothing was reserved",
                                            "instance":"/internal/stock-reservations","code":"INSUFFICIENT_STOCK",
                                            "articles":[{"articleId":"8a1c3f2e-4b5d-4c6e-9f70-1a2b3c4d5e6f",
                                            "requested":3,"available":1}]}""")))})
    public ResponseEntity<OrderReservations> reserve(@Valid @RequestBody ReserveRequest request) {
        List<OrderReservationService.Line> lines = request.lines().stream()
                .map(line -> new OrderReservationService.Line(line.articleId(), line.quantity()))
                .toList();
        OrderReservationService.Result result = service.reserve(request.orderId(), lines);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.reservations());
    }

    @PostMapping("/{orderId}/release")
    @Operation(summary = "Release the reservations of an order (cancelled order): the quantities go back on sale",
            responses = {
                    @ApiResponse(responseCode = "200",
                            description = "Released, or already released (then nothing changes)",
                            content = @Content(mediaType = JSON, schema = @Schema(implementation = OrderReservations.class))),
                    @ApiResponse(responseCode = "400", description = "INVALID_BODY: orderId is not a UUID",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "401", description = "Missing or wrong internal key",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "RESERVATION_NOT_FOUND: no reservation for this order",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "INVALID_RESERVATION_STATE: already CONSUMED "
                            + "(picked up), nothing changed; or STALE_STOCK_VERSION",
                            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))})
    public OrderReservations release(@PathVariable UUID orderId) {
        return service.release(orderId);
    }

    public record ReserveRequest(
            @Schema(description = "Generated by order-service before the call. Replaying the same orderId with "
                    + "the same lines returns the existing reservations.")
            @NotNull UUID orderId,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid ReservationLine> lines) {
    }

    public record ReservationLine(@NotNull UUID articleId, @NotNull @Positive Integer quantity) {
    }
}
