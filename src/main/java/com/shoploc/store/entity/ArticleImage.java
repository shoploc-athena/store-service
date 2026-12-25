package com.shoploc.store.entity;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "article_image")
public class ArticleImage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID articleId;

    @Column(nullable = false, updatable = false, length = 100)
    private String fileName;

    @Column(nullable = false, updatable = false, length = 50)
    private String contentType;

    @Column(nullable = false, updatable = false)
    private Long sizeBytes;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ArticleImage() {
    }

    public ArticleImage(UUID articleId, String fileName, String contentType, long sizeBytes) {
        this.articleId = articleId;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public UUID getId() { return id; }
    public UUID getArticleId() { return articleId; }
    public String getFileName() { return fileName; }
    public String getContentType() { return contentType; }
    public Long getSizeBytes() { return sizeBytes; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
