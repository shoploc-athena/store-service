package com.shoploc.store.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.config.ImageProperties;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StoreRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ArticleImageApiTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-test";
    private static final String MERCHANT = "MERCHANT";
    private static final String CODE = "$.code";
    private static final String IMAGE_URL = "/api/articles/{articleId}/images/{imageId}";
    private static final String UPLOAD_URL = "/api/stores/{storeId}/articles/{articleId}/images";
    private static final String DELETE_URL = "/api/stores/{storeId}/articles/{articleId}/images/{imageId}";

    @Autowired MockMvc mvc;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired JdbcTemplate jdbc;
    @Autowired ImageProperties properties;

    private UUID owner;
    private UUID storeId;
    private String ownerToken;

    @BeforeEach
    void setUp() {
        owner = UUID.randomUUID();
        storeId = stores.saveAndFlush(new Store(owner, "Image store", "Address", StoreStatus.ACTIVE, 30)).getId();
        ownerToken = token(owner);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM article_image WHERE article_id IN (SELECT id FROM article WHERE store_id = ?)", storeId);
        jdbc.update("DELETE FROM article WHERE store_id = ?", storeId);
        jdbc.update("DELETE FROM store WHERE id = ?", storeId);
    }

    @Test
    void ownerUploadsAndPublicDownloadsResizedImageWithCache() throws Exception {
        UUID articleId = createArticle(true);

        String body = upload(articleId, ownerToken, jpeg(3000, 2000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andReturn().getResponse().getContentAsString();
        String imageId = JsonPath.read(body, "$.id");

        MvcResult result = mvc.perform(get(IMAGE_URL, articleId, imageId))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(header().exists("ETag"))
                .andExpect(header().string("Cache-Control", containsString("max-age")))
                .andReturn();
        BufferedImage downloaded = ImageIO.read(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()));
        assertThat(downloaded.getWidth()).isEqualTo(1200);
        assertThat(downloaded.getHeight()).isEqualTo(800);

        String etag = result.getResponse().getHeader("ETag");
        mvc.perform(get(IMAGE_URL, articleId, imageId).header("If-None-Match", etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void imageOfUnpublishedArticleIsNotPublic() throws Exception {
        UUID articleId = createArticle(false);
        String body = upload(articleId, ownerToken, png(50, 50)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String imageId = JsonPath.read(body, "$.id");

        mvc.perform(get(IMAGE_URL, articleId, imageId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("IMAGE_NOT_FOUND"));
    }

    @Test
    void textFileNamedJpgIsRejected() throws Exception {
        UUID articleId = createArticle(true);
        MockMultipartFile fake = new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                "this is not an image".getBytes(StandardCharsets.UTF_8));

        upload(articleId, ownerToken, fake)
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath(CODE).value("UNSUPPORTED_IMAGE_TYPE"));
    }

    @Test
    void fileLargerThanTwoMegabytesIsRejected() throws Exception {
        UUID articleId = createArticle(true);
        MockMultipartFile big = new MockMultipartFile("file", "big.png", "image/png", new byte[2 * 1024 * 1024 + 1]);

        upload(articleId, ownerToken, big)
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath(CODE).value("IMAGE_TOO_LARGE"));
    }

    @Test
    void fourthImageIsRejected() throws Exception {
        UUID articleId = createArticle(true);
        for (int i = 0; i < 3; i++) {
            upload(articleId, ownerToken, png(20, 20)).andExpect(status().isCreated());
        }

        upload(articleId, ownerToken, png(20, 20))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("IMAGE_LIMIT_REACHED"));
    }

    @Test
    void parallelUploadsNeverExceedTheLimit() throws Exception {
        UUID articleId = createArticle(true);
        int attempts = 6;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                Callable<Integer> task = () -> {
                    start.await();
                    return upload(articleId, ownerToken, png(20, 20)).andReturn().getResponse().getStatus();
                };
                results.add(pool.submit(task));
            }
            start.countDown();
            int created = 0;
            for (Future<Integer> result : results) {
                if (result.get() == 201) {
                    created++;
                }
            }
            assertThat(created).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM article_image WHERE article_id = ?",
                Long.class, articleId)).isEqualTo(3L);
    }

    @Test
    void anotherMerchantCannotUploadAndAnonymousIsRefused() throws Exception {
        UUID articleId = createArticle(true);

        upload(articleId, token(UUID.randomUUID()), png(20, 20)).andExpect(status().isForbidden());
        mvc.perform(multipart(UPLOAD_URL, storeId, articleId).file(png(20, 20)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteRemovesTheRowAndTheFile() throws Exception {
        UUID articleId = createArticle(true);
        String body = upload(articleId, ownerToken, png(30, 30)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String imageId = JsonPath.read(body, "$.id");
        String fileName = jdbc.queryForObject("SELECT file_name FROM article_image WHERE id = ?::uuid",
                String.class, imageId);
        assertThat(Files.exists(properties.dir().toAbsolutePath().resolve(fileName))).isTrue();

        mvc.perform(delete(DELETE_URL, storeId, articleId, imageId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        assertThat(Files.exists(properties.dir().toAbsolutePath().resolve(fileName))).isFalse();
        mvc.perform(get(IMAGE_URL, articleId, imageId)).andExpect(status().isNotFound());
        mvc.perform(delete(DELETE_URL, storeId, articleId, imageId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("IMAGE_NOT_FOUND"));
    }

    private ResultActions upload(UUID articleId, String token, MockMultipartFile file) throws Exception {
        return mvc.perform(multipart(UPLOAD_URL, storeId, articleId).file(file)
                .header("Authorization", "Bearer " + token));
    }

    private UUID createArticle(boolean published) {
        Article article = new Article(storeId, "Article " + UUID.randomUUID(), 100L, ArticleType.SERVICE);
        article.setPublished(published);
        return articles.saveAndFlush(article).getId();
    }

    private static MockMultipartFile jpeg(int width, int height) throws IOException {
        return new MockMultipartFile("file", "photo.jpg", "image/jpeg", encode("jpg", width, height));
    }

    private static MockMultipartFile png(int width, int height) throws IOException {
        return new MockMultipartFile("file", "photo.png", "image/png", encode("png", width, height));
    }

    private static byte[] encode(String format, int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private static String token(UUID user) {
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        var claims = JwtClaimsSet.builder().subject(user.toString()).claim("role", MERCHANT).claim("city", "lille")
                .issuedAt(Instant.now().minusSeconds(60)).expiresAt(Instant.now().plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
