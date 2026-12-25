package com.shoploc.store.controller;

import java.time.Duration;
import java.util.UUID;
import com.shoploc.store.service.ArticleImageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

@RestController
@RequestMapping("/api/articles/{articleId}/images")
@Tag(name = "Article images", description = "Public image download")
public class PublicImageController {

    private static final Duration CACHE_DURATION = Duration.ofHours(1);

    private final ArticleImageService service;

    public PublicImageController(ArticleImageService service) {
        this.service = service;
    }

    @GetMapping("/{imageId}")
    @Operation(summary = "Download an image of a published article (public)", responses = {
            @ApiResponse(responseCode = "200", description = "The image"),
            @ApiResponse(responseCode = "304", description = "Not modified"),
            @ApiResponse(responseCode = "404", description = "Image not found or article not published")})
    public ResponseEntity<byte[]> get(@PathVariable UUID articleId, @PathVariable UUID imageId,
                                      WebRequest request) {
        ArticleImageService.ImageFile image = service.findPublished(articleId, imageId);

        // An image never changes (a new upload gets a new id), so its id is a perfect ETag.
        String etag = "\"" + image.id() + "\"";
        CacheControl cache = CacheControl.maxAge(CACHE_DURATION).cachePublic();
        if (request.checkNotModified(etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).cacheControl(cache).build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .eTag(etag)
                .cacheControl(cache)
                .body(service.read(image));
    }
}
