package com.shoploc.store.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings of the article images (shoploc.images.*). Every value has a default. */
@ConfigurationProperties(prefix = "shoploc.images")
public record ImageProperties(
        @DefaultValue("/data/images") Path dir,
        @DefaultValue("3") int maxPerArticle,
        @DefaultValue("2097152") long maxBytes,
        @DefaultValue("1200") int maxSide,
        @DefaultValue("16000000") long maxPixels) {
}
