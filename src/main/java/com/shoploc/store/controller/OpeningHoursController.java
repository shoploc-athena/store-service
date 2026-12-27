package com.shoploc.store.controller;

import java.util.List;
import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.shoploc.store.dto.OpeningHoursRange;
import com.shoploc.store.service.OpeningHoursService;

@RestController
@RequestMapping("/api/stores/{id}/opening-hours")
@Tag(name = "Opening hours", description = "Usual opening hours of a store, for each day of the week")
public class OpeningHoursController {

    private static final String UNAUTHORIZED = "Missing, expired or invalid token";

    private final OpeningHoursService service;

    public OpeningHoursController(OpeningHoursService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Read the opening hours of a store",
            description = "No authentication needed. Sorted by day (1 = Monday) then by opening time; "
                    + "an empty list means the store is closed all week. A disabled store is only visible to its owner.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "The ranges of the week"),
                    @ApiResponse(responseCode = "404", description = "Unknown or disabled store (STORE_NOT_FOUND)")})
    public List<OpeningHoursRange> read(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.read(id, jwt == null ? null : UUID.fromString(jwt.getSubject()));
    }

    @PutMapping
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Replace the opening hours of the merchant's store",
            description = "Send the whole week: the list replaces every saved range, in one transaction. "
                    + "Times are HH:mm in the local time of the store. A range closes after it opens and cannot "
                    + "cross midnight; at most 4 ranges per day; two ranges of the same day must not overlap "
                    + "(a range may start when the previous one ends). An empty list closes the store all week.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Hours saved; the new week, sorted"),
                    @ApiResponse(responseCode = "400", description = "Invalid list (VALIDATION_ERROR, one entry per "
                            + "field) or unreadable body (INVALID_BODY): nothing changed"),
                    @ApiResponse(responseCode = "401", description = UNAUTHORIZED),
                    @ApiResponse(responseCode = "403", description = "Not a merchant, or not the owner of this store"),
                    @ApiResponse(responseCode = "404", description = "Unknown store (STORE_NOT_FOUND)")})
    public List<OpeningHoursRange> replace(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                                           @RequestBody List<OpeningHoursRange> ranges) {
        return service.replace(id, jwt, ranges);
    }
}
