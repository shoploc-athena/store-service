package com.shoploc.store.controller;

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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import com.shoploc.store.dto.CreateStoreRequest;
import com.shoploc.store.dto.PublicStoreResponse;
import com.shoploc.store.dto.StoreResponse;
import com.shoploc.store.dto.UpdateStoreRequest;
import com.shoploc.store.entity.Store;
import com.shoploc.store.service.StoreService;

@RestController
@RequestMapping("/api/stores")
@Tag(name = "Stores", description = "Store profile of a merchant")
public class StoreController {

    private static final String BEARER = "bearerAuth";
    private static final String UNAUTHORIZED = "Missing, expired or invalid token";

    private final StoreService service;

    public StoreController(StoreService service) {
        this.service = service;
    }

    @PostMapping
    @SecurityRequirement(name = BEARER)
    @Operation(summary = "Create the store of the authenticated merchant",
            description = "The owner is the subject of the token and the status is ACTIVE. "
                    + "A merchant account has a single store.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Store created; Location gives its URL"),
                    @ApiResponse(responseCode = "400", description = "Invalid body (VALIDATION_ERROR or INVALID_BODY)"),
                    @ApiResponse(responseCode = "401", description = UNAUTHORIZED),
                    @ApiResponse(responseCode = "403", description = "The caller is not a merchant"),
                    @ApiResponse(responseCode = "409", description = "The merchant already has a store (STORE_ALREADY_EXISTS)")})
    public ResponseEntity<StoreResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody CreateStoreRequest request) {
        StoreResponse store = service.create(userId(jwt), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(store.id()).toUri();
        return ResponseEntity.created(location).body(store);
    }

    @GetMapping("/mine")
    @SecurityRequirement(name = BEARER)
    @Operation(summary = "Read the store of the authenticated merchant", responses = {
            @ApiResponse(responseCode = "200", description = "The store, with its status and version"),
            @ApiResponse(responseCode = "401", description = UNAUTHORIZED),
            @ApiResponse(responseCode = "403", description = "The caller is not a merchant"),
            @ApiResponse(responseCode = "404", description = "The merchant has no store (STORE_NOT_FOUND)")})
    public StoreResponse mine(@AuthenticationPrincipal Jwt jwt) {
        return service.mine(userId(jwt));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Public page of a store",
            description = "No authentication needed. A disabled store is only visible to its owner.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Public profile of the store"),
                    @ApiResponse(responseCode = "404", description = "Unknown or disabled store (STORE_NOT_FOUND)")})
    public PublicStoreResponse publicProfile(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.publicProfile(id, jwt == null ? null : userId(jwt));
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = BEARER)
    @Operation(summary = "Replace the profile of the merchant's store",
            description = "Send the whole profile and the version read before; the version increases on each "
                    + "change. latitude and longitude set to null remove the position. "
                    + "The owner and the status cannot be changed.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Store updated, with its new version"),
                    @ApiResponse(responseCode = "400", description = "Invalid body (VALIDATION_ERROR or INVALID_BODY)"),
                    @ApiResponse(responseCode = "401", description = UNAUTHORIZED),
                    @ApiResponse(responseCode = "403", description = "Not a merchant, or not the owner of this store"),
                    @ApiResponse(responseCode = "404", description = "Unknown store (STORE_NOT_FOUND)"),
                    @ApiResponse(responseCode = "409", description = "Stale version (STALE_STORE_VERSION): nothing changed")})
    public StoreResponse update(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                                @Valid @RequestBody UpdateStoreRequest request) {
        return service.update(id, jwt, request);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
