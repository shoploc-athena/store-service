package com.shoploc.store.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.shoploc.store.config.ImageProperties;
import com.shoploc.store.entity.ArticleImage;
import com.shoploc.store.exception.ArticleNotFoundException;
import com.shoploc.store.exception.ImageException;
import com.shoploc.store.repository.ArticleImageRepository;
import com.shoploc.store.entity.Article;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.store.StoreOwnershipChecker;

@Service
public class ArticleImageService {

    private final StoreOwnershipChecker ownership;
    private final ArticleRepository articles;
    private final ArticleImageRepository images;
    private final ImageProcessor processor;
    private final ImageStorage storage;
    private final ImageProperties properties;

    public ArticleImageService(StoreOwnershipChecker ownership, ArticleRepository articles,
                               ArticleImageRepository images, ImageProcessor processor,
                               ImageStorage storage, ImageProperties properties) {
        this.ownership = ownership;
        this.articles = articles;
        this.images = images;
        this.processor = processor;
        this.storage = storage;
        this.properties = properties;
    }

    /** What the owner receives after an upload. */
    public record ImageResponse(UUID id, String url, String contentType, long sizeBytes) {
    }

    /** What the public route needs to send the file. */
    public record ImageFile(UUID id, String fileName, String contentType) {
    }

    @Transactional
    public ImageResponse add(UUID storeId, UUID articleId, Jwt jwt, MultipartFile file) {
        ownership.requireOwnedStore(storeId, jwt);
        Article article = lockArticle(storeId, articleId);

        if (images.countByArticleId(article.getId()) >= properties.maxPerArticle()) {
            throw ImageException.limitReached(properties.maxPerArticle());
        }

        ImageProcessor.ProcessedImage clean = processor.process(readUpload(file));
        String fileName = UUID.randomUUID() + "." + clean.extension();

        // Database first, then the file: if the file cannot be written, the row is rolled back.
        ArticleImage saved = images.saveAndFlush(
                new ArticleImage(articleId, fileName, clean.contentType(), clean.bytes().length));
        storage.save(fileName, clean.bytes());

        return new ImageResponse(saved.getId(), publicUrl(articleId, saved.getId()),
                saved.getContentType(), saved.getSizeBytes());
    }

    @Transactional
    public void delete(UUID storeId, UUID articleId, UUID imageId, Jwt jwt) {
        ownership.requireOwnedStore(storeId, jwt);
        lockArticle(storeId, articleId);
        ArticleImage image = images.findByIdAndArticleId(imageId, articleId)
                .orElseThrow(() -> ImageException.notFound(imageId));

        // Database row first, then the file: if the file cannot be deleted, the row comes back.
        images.delete(image);
        images.flush();
        storage.delete(image.getFileName());
    }

    /** Public route: only the images of a published article are visible. */
    @Transactional(readOnly = true)
    public ImageFile findPublished(UUID articleId, UUID imageId) {
        articles.findById(articleId)
                .filter(article -> Boolean.TRUE.equals(article.getPublished()))
                .orElseThrow(() -> ImageException.notFound(imageId));
        ArticleImage image = images.findByIdAndArticleId(imageId, articleId)
                .orElseThrow(() -> ImageException.notFound(imageId));
        return new ImageFile(image.getId(), image.getFileName(), image.getContentType());
    }

    public byte[] read(ImageFile image) {
        return storage.read(image.fileName());
    }

    private Article lockArticle(UUID storeId, UUID articleId) {
        return articles.lockByIdAndStoreId(articleId, storeId)
                .orElseThrow(() -> new ArticleNotFoundException(articleId));
    }

    private byte[] readUpload(MultipartFile file) {
        if (file.getSize() > properties.maxBytes()) {
            throw ImageException.tooLarge("The file is larger than " + properties.maxBytes() + " bytes");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the uploaded file", e);
        }
    }

    public static String publicUrl(UUID articleId, UUID imageId) {
        return "/api/articles/" + articleId + "/images/" + imageId;
    }
}
