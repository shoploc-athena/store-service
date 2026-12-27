package com.shoploc.store.controller;

import java.net.URI;
import java.util.UUID;
import com.shoploc.store.service.ArticleImageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/stores/{storeId}/articles/{articleId}/images")
@Tag(name = "Article images", description = "Store owner image management")
@SecurityRequirement(name = "bearerAuth")
public class ArticleImageController {

    private final ArticleImageService service;

    public ArticleImageController(ArticleImageService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Add an image (JPEG or PNG, 2 MB max, 3 images max per article)", responses = {
            @ApiResponse(responseCode = "201", description = "Image added"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Not the owner"),
            @ApiResponse(responseCode = "404", description = "Store or article not found"),
            @ApiResponse(responseCode = "409", description = "The article already has 3 images"),
            @ApiResponse(responseCode = "413", description = "File too large"),
            @ApiResponse(responseCode = "415", description = "Not a JPEG or PNG image")})
    public ResponseEntity<ArticleImageService.ImageResponse> add(@PathVariable UUID storeId,
                                                                 @PathVariable UUID articleId, @AuthenticationPrincipal Jwt jwt,
                                                                 @RequestPart("file") MultipartFile file) {
        ArticleImageService.ImageResponse image = service.add(storeId, articleId, jwt, file);
        return ResponseEntity.created(URI.create(image.url())).body(image);
    }

    @DeleteMapping("/{imageId}")
    @Operation(summary = "Delete an image", responses = {
            @ApiResponse(responseCode = "204", description = "Image deleted"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Not the owner"),
            @ApiResponse(responseCode = "404", description = "Store, article or image not found")})
    public ResponseEntity<Void> delete(@PathVariable UUID storeId, @PathVariable UUID articleId,
                                       @PathVariable UUID imageId, @AuthenticationPrincipal Jwt jwt) {
        service.delete(storeId, articleId, imageId, jwt);
        return ResponseEntity.noContent().build();
    }
}
