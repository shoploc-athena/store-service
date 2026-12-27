package com.shoploc.store.controller;

import com.shoploc.store.dto.CatalogArticle;
import com.shoploc.store.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Products", description = "Public catalogue of published products and services")
public class ProductController {

    private final CatalogService catalog;

    public ProductController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @Operation(summary = "List published articles from active stores",
            description = "Public, ordered by name then ID. Prices are integer cents. "
                    + "Services are always in stock; product stock is availableQuantity > 0. "
                    + "Exact quantities and internal image metadata are not exposed.",
            responses = {
                @ApiResponse(responseCode = "200", description = "Page of articles including image IDs and URLs"),
                @ApiResponse(responseCode = "400", description = "Invalid store ID or pagination parameters",
                        content = @Content)
            })
    public Page<CatalogArticle> findAll(@RequestParam(required = false) UUID storeId,
            @Parameter(schema = @Schema(minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") int page,
            @Parameter(schema = @Schema(minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page must be non-negative, size must be between 1 and 100, and the offset must fit in an integer");
        }
        return catalog.list(storeId, page, size);
    }
}
