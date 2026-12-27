package com.shoploc.store.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;
import com.shoploc.store.config.ImageProperties;
import com.shoploc.store.exception.ImageException;

/**
 * Checks that an uploaded file really is a JPEG or a PNG (by reading its content, never its name),
 * shrinks it if it is too big and writes it again. Writing it again drops every metadata
 * (EXIF, GPS position, comments...).
 */
@Component
public class ImageProcessor {

    private static final String JPEG = "jpeg";
    private static final String PNG = "png";
    private static final float JPEG_QUALITY = 0.85f;

    private final ImageProperties properties;

    public ImageProcessor(ImageProperties properties) {
        this.properties = properties;
    }

    /** The clean image, ready to be stored. */
    public record ProcessedImage(byte[] bytes, String contentType, String extension) {

        // A record compares arrays by address: we compare their content instead.
        @Override
        public boolean equals(Object other) {
            return other instanceof ProcessedImage(byte[] otherBytes, String otherType, String otherExtension)
                    && Arrays.equals(bytes, otherBytes)
                    && contentType.equals(otherType)
                    && extension.equals(otherExtension);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(contentType, extension) + Arrays.hashCode(bytes);
        }

        @Override
        public String toString() {
            return "ProcessedImage[" + bytes.length + " bytes, " + contentType + "]";
        }
    }

    public ProcessedImage process(byte[] upload) {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(upload))) {
            ImageReader reader = findReader(input);
            // The reader is released automatically at the end of the block
            try (Closeable disposeReader = reader::dispose) {
                reader.setInput(input);
                checkNumberOfPixels(reader);
                BufferedImage original = reader.read(0);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                return write(resize(original, format), format);
            }
        } catch (ImageException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // The file looks like an image but cannot be read (damaged file, unsupported colours...)
            throw ImageException.unsupportedType();
        }
    }

    /** Looks for a reader that recognises the content of the file, and accepts only JPEG and PNG. */
    private static ImageReader findReader(ImageInputStream input) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
        while (readers.hasNext()) {
            ImageReader reader = readers.next();
            String format = reader.getFormatName().toLowerCase(Locale.ROOT);
            if (JPEG.equals(format) || PNG.equals(format)) {
                return reader;
            }
            reader.dispose();
        }
        throw ImageException.unsupportedType();
    }

    /** Refuses huge pictures before decoding them: a tiny file can contain billions of pixels. */
    private void checkNumberOfPixels(ImageReader reader) throws IOException {
        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
        if (pixels > properties.maxPixels()) {
            throw ImageException.tooLarge("The image has too many pixels");
        }
    }

    /** Shrinks the image so that its longest side is at most maxSide pixels. Never enlarges it. */
    private BufferedImage resize(BufferedImage original, String format) {
        int width = original.getWidth();
        int height = original.getHeight();
        double scale = Math.min(1.0, (double) properties.maxSide() / Math.max(width, height));
        int newWidth = Math.max(1, (int) Math.round(width * scale));
        int newHeight = Math.max(1, (int) Math.round(height * scale));

        // A JPEG has no transparency, a PNG can have some.
        boolean keepAlpha = PNG.equals(format) && original.getColorModel().hasAlpha();
        int type = keepAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;

        BufferedImage result = new BufferedImage(newWidth, newHeight, type);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(original, 0, 0, newWidth, newHeight, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    /** Writes the pixels only: no metadata is given to the writer, so none is written. */
    private static ProcessedImage write(BufferedImage image, String format) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName(format).next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        // The writer and the output stream are released automatically at the end of the block
        try (Closeable disposeWriter = writer::dispose;
             ImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            ImageWriteParam parameters = writer.getDefaultWriteParam();
            if (JPEG.equals(format)) {
                parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                parameters.setCompressionQuality(JPEG_QUALITY);
            }
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), parameters);
        }
        return JPEG.equals(format)
                ? new ProcessedImage(bytes.toByteArray(), "image/jpeg", "jpg")
                : new ProcessedImage(bytes.toByteArray(), "image/png", "png");
    }
}