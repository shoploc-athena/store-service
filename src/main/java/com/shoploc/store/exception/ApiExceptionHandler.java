package com.shoploc.store.exception;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.Map;
import com.shoploc.store.store.ArticleController;
import com.shoploc.store.store.StockController;
import com.shoploc.store.store.StoreController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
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

    @RestControllerAdvice(assignableTypes = StoreController.class)
    public static class StoreErrors {
        private static final String CODE = "code";

        @ExceptionHandler(StoreAlreadyExistsException.class)
        public ProblemDetail handleStoreAlreadyExists(StoreAlreadyExistsException e) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
            problem.setProperty(CODE, "STORE_ALREADY_EXISTS");
            return problem;
        }

        /** Stale version sent by the client, or a change saved by someone else at the same time. */
        @ExceptionHandler(OptimisticLockingFailureException.class)
        public ProblemDetail handleStaleStoreVersion(OptimisticLockingFailureException e) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                    "The store was changed in the meantime: read it again before saving");
            problem.setProperty(CODE, "STALE_STORE_VERSION");
            return problem;
        }

        /** Bean Validation errors, one entry per invalid field. */
        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ProblemDetail handleInvalidStore(MethodArgumentNotValidException e) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid store");
            problem.setProperty(CODE, "VALIDATION_ERROR");
            problem.setProperty("errors", e.getBindingResult().getFieldErrors().stream()
                    .sorted(Comparator.comparing(FieldError::getField))
                    .map(error -> Map.of("field", error.getField(),
                            "message", String.valueOf(error.getDefaultMessage())))
                    .toList());
            return problem;
        }

        /** Malformed JSON or a value of the wrong type (for example a text instead of a number). */
        @ExceptionHandler(HttpMessageNotReadableException.class)
        public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException e) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Malformed JSON or value of the wrong type");
            problem.setProperty(CODE, "INVALID_BODY");
            return problem;
        }
    }
}
