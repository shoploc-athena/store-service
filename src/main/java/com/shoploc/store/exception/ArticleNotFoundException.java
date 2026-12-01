package com.shoploc.store.exception;

import java.util.UUID;

public class ArticleNotFoundException extends RuntimeException {
    public ArticleNotFoundException(UUID articleId) {
        super("Article not found: " + articleId);
    }
}
