package com.shoploc.store.product;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.shoploc.store.store.ArticleRepository;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Products", description = "Catalogue of articles")
public class ProductController {

    private final ArticleRepository articleRepository;

    public ProductController(ArticleRepository articleRepository) {
        this.articleRepository = articleRepository;
    }

    @GetMapping
    @Operation(summary = "List all published articles with their details",
            description = "Returns articles with id, storeId, name, description, priceCents (in cents), type (PRODUCT or SERVICE), and published status")
    public List<ArticleResponse> findAll() {
        return articleRepository.findAll().stream()
                .map(article -> new ArticleResponse(
                        article.getId(),
                        article.getStoreId(),
                        article.getName(),
                        article.getDescription(),
                        article.getPriceCents(),
                        article.getType(),
                        article.getPublished()
                ))
                .toList();
    }
}
