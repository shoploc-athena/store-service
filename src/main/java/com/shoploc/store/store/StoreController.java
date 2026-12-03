package com.shoploc.store.store;

import java.net.URI;
import java.util.UUID;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/stores")
@Tag(name = "Stores", description = "Store profile of a merchant")
public class StoreController {

    private final StoreService service;

    public StoreController(StoreService service) {
        this.service = service;
    }

    @PostMapping
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Create the store of the authenticated merchant",
            description = "The owner is the subject of the token and the status is ACTIVE. "
                    + "A merchant account has a single store.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Store created; Location gives its URL"),
                    @ApiResponse(responseCode = "400", description = "Invalid body (VALIDATION_ERROR or INVALID_BODY)"),
                    @ApiResponse(responseCode = "401", description = "Missing, expired or invalid token"),
                    @ApiResponse(responseCode = "403", description = "The caller is not a merchant"),
                    @ApiResponse(responseCode = "409", description = "The merchant already has a store (STORE_ALREADY_EXISTS)")})
    public ResponseEntity<StoreResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody CreateStoreRequest request) {
        StoreResponse store = service.create(UUID.fromString(jwt.getSubject()), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(store.id()).toUri();
        return ResponseEntity.created(location).body(store);
    }
}
