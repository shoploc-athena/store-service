package com.shoploc.store.exception;

import java.sql.SQLException;
import com.shoploc.store.store.ArticleController;
import com.shoploc.store.store.StockController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Turns our exceptions into HTTP errors (format application/problem+json). */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(StoreNotFoundException.class)
    public ProblemDetail handleStoreNotFound(StoreNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setProperty("code", "STORE_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(ArticleNotFoundException.class)
    public ProblemDetail handleArticleNotFound(ArticleNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setProperty("code", "ARTICLE_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(ImageException.class)
    public ProblemDetail handleImage(ImageException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(e.getStatus(), e.getMessage());
        problem.setProperty("code", e.getCode());
        return problem;
    }

    @ExceptionHandler(StockException.class)
    public ProblemDetail handleStock(StockException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(e.getStatus(), e.getMessage());
        problem.setProperty("code", e.getCode());
        return problem;
    }

    /** Thrown by Spring before our code runs, when the file is bigger than spring.servlet.multipart.max-file-size. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail handleUploadTooLarge(MaxUploadSizeExceededException e) {
        return handleImage(ImageException.tooLarge("The uploaded file is too large"));
    }

    /** Two writers changed the same stock at the same time: the second one gets 409 and must re-read. */
    @RestControllerAdvice(assignableTypes = StockController.class)
    public static class StockConflicts {
        @ExceptionHandler(OptimisticLockingFailureException.class)
        public ProblemDetail handleStaleStock(OptimisticLockingFailureException e) {
            StockException stale = StockException.staleVersion();
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(stale.getStatus(), stale.getMessage());
            problem.setProperty("code", stale.getCode());
            return problem;
        }
    }

    @RestControllerAdvice(assignableTypes = ArticleController.class)
    public static class ArticleConflicts {
        @ExceptionHandler(OptimisticLockingFailureException.class)
        public ProblemDetail handleStaleArticleVersion(OptimisticLockingFailureException e) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Stale article version");
            problem.setProperty("code", "STALE_ARTICLE_VERSION");
            return problem;
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        public ProblemDetail handleDuplicateArticleName(DataIntegrityViolationException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())
                        && sql.getMessage() != null && sql.getMessage().contains("article_name_unique_per_store")) {
                    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Article name already used");
                    problem.setProperty("code", "ARTICLE_NAME_ALREADY_USED");
                    return problem;
                }
            }
            throw e;
        }
    }
}
