-- Images of an article (the files themselves are stored in IMAGES_DIR)
CREATE TABLE article_image (
                               id           UUID PRIMARY KEY,
                               article_id   UUID         NOT NULL REFERENCES article(id) ON DELETE CASCADE,
                               file_name    VARCHAR(100) NOT NULL UNIQUE,
                               content_type VARCHAR(50)  NOT NULL,
                               size_bytes   BIGINT       NOT NULL CHECK (size_bytes > 0),
                               created_at   TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_article_image_article_id ON article_image(article_id);