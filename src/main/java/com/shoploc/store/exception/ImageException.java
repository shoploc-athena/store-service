package com.shoploc.store.exception;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** An error about an article image. The HTTP status and the code are chosen by the static methods. */
public class ImageException extends RuntimeException {

    private final transient HttpStatusCode status;
    private final String code;

    private ImageException(HttpStatusCode status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    /** 415: the content is not a JPEG or a PNG. */
    public static ImageException unsupportedType() {
        return new ImageException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_IMAGE_TYPE",
                "Only JPEG and PNG images are accepted");
    }

    /** 413: the file or the picture is too big. */
    public static ImageException tooLarge(String message) {
        return new ImageException(HttpStatusCode.valueOf(413), "IMAGE_TOO_LARGE", message);
    }

    /** 409: the article already has the maximum number of images. */
    public static ImageException limitReached(int maximum) {
        return new ImageException(HttpStatus.CONFLICT, "IMAGE_LIMIT_REACHED",
                "An article can have at most " + maximum + " images");
    }

    /** 404: no such image for this article. */
    public static ImageException notFound(UUID imageId) {
        return new ImageException(HttpStatus.NOT_FOUND, "IMAGE_NOT_FOUND", "Image not found: " + imageId);
    }

    public HttpStatusCode getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
