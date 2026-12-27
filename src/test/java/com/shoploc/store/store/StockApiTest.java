package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StoreRepository;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shoploc.store.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StockApiTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-test";
    private static final String STOCK_URL = "/api/stores/{storeId}/articles/{articleId}/stock";
    private static final String RESERVE_URL = STOCK_URL + "/reservations";
    private static final String CODE = "$.code";

    @Autowired MockMvc mvc;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockRepository stocks;

    private UUID owner;
    private UUID storeId;
    private UUID articleId;

    @BeforeEach
    void setUp() {
        owner = UUID.randomUUID();
        storeId = stores.saveAndFlush(new Store(owner, "Stock API store", "Address", StoreStatus.ACTIVE, 30)).getId();
        articleId = articles.saveAndFlush(new Article(storeId, "Flour", 250L, ArticleType.PRODUCT)).getId();
        Stock stock = new Stock(articleId);
        stock.setAvailableQuantity(10);
        stocks.saveAndFlush(stock);
    }

    @Test
    void anyoneCanReadStock() throws Exception {
        mvc.perform(get(STOCK_URL, storeId, articleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(10))
                .andExpect(jsonPath("$.outOfStock").value(false));
    }

    @Test
    void unknownArticleReturns404() throws Exception {
        mvc.perform(get(STOCK_URL, storeId, UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("ARTICLE_NOT_FOUND"));
    }

    @Test
    void ownerUpdatesStock() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":0,\"version\":0}", merchant(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outOfStock").value(true))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void staleVersionReturns409() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":3,\"version\":5}", merchant(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("STALE_STOCK_VERSION"));
    }

    @Test
    void negativeQuantityReturns400() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":-1,\"version\":0}", merchant(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("INVALID_QUANTITY"));
    }

    @Test
    void nonIntegerQuantityReturns400() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":\"ten\",\"version\":0}", merchant(owner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingVersionReturns400() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":3}", merchant(owner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void quantityTooLargeForIntReturns400() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":99999999999,\"version\":0}",
                        merchant(owner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void releaseGivesStockBack() throws Exception {
        String token = orderService();
        String body = mvc.perform(json(post(RESERVE_URL, storeId, articleId), reserveBody(UUID.randomUUID(), 4), token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String reservationId = JsonPath.read(body, "$.id");

        mvc.perform(post(RESERVE_URL + "/{id}/release", storeId, articleId, reservationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));
        mvc.perform(get(STOCK_URL, storeId, articleId))
                .andExpect(jsonPath("$.availableQuantity").value(10))
                .andExpect(jsonPath("$.reservedQuantity").value(0));
    }

    @Test
    void anonymousCannotUpdate() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":3,\"version\":0}", null))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void otherMerchantCannotUpdate() throws Exception {
        mvc.perform(json(put(STOCK_URL, storeId, articleId), "{\"availableQuantity\":3,\"version\":0}",
                        merchant(UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousCannotReserve() throws Exception {
        mvc.perform(json(post(RESERVE_URL, storeId, articleId), reserveBody(UUID.randomUUID(), 1), null))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reserveConsumeAndReplayFlow() throws Exception {
        String token = orderService();
        UUID order = UUID.randomUUID();
        String body = mvc.perform(json(post(RESERVE_URL, storeId, articleId), reserveBody(order, 4), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andReturn().getResponse().getContentAsString();
        String reservationId = JsonPath.read(body, "$.id");

        mvc.perform(json(post(RESERVE_URL, storeId, articleId), reserveBody(order, 4), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reservationId));

        for (int i = 0; i < 2; i++) {
            mvc.perform(post(RESERVE_URL + "/{id}/consume", storeId, articleId, reservationId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONSUMED"));
        }
        mvc.perform(get(STOCK_URL, storeId, articleId))
                .andExpect(jsonPath("$.availableQuantity").value(6))
                .andExpect(jsonPath("$.reservedQuantity").value(0));

        mvc.perform(post(RESERVE_URL + "/{id}/release", storeId, articleId, reservationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("INVALID_RESERVATION_STATE"));
    }

    @Test
    void customerCannotReserveConsumeOrRelease() throws Exception {
        assertReservationsForbidden(token(UUID.randomUUID(), "CUSTOMER"));
    }

    @Test
    void merchantCannotReserveConsumeOrReleaseEvenOnOwnStore() throws Exception {
        assertReservationsForbidden(merchant(owner));
    }

    @Test
    void serviceArticleReturns409() throws Exception {
        UUID serviceId = articles.saveAndFlush(new Article(storeId, "Repair", 500L, ArticleType.SERVICE)).getId();
        mvc.perform(get(STOCK_URL, storeId, serviceId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("NOT_A_PRODUCT"));
        mvc.perform(json(put(STOCK_URL, storeId, serviceId), "{\"availableQuantity\":3,\"version\":0}", merchant(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("NOT_A_PRODUCT"));
    }

    @Test
    void reserveTooMuchReturns409() throws Exception {
        mvc.perform(json(post(RESERVE_URL, storeId, articleId), reserveBody(UUID.randomUUID(), 11),
                        orderService()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("INSUFFICIENT_STOCK"));
    }

    @Test
    void reserveWithoutOrderIdReturns400() throws Exception {
        mvc.perform(json(post(RESERVE_URL, storeId, articleId), "{\"quantity\":1}", orderService()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void releaseUnknownReservationReturns404() throws Exception {
        mvc.perform(post(RESERVE_URL + "/{id}/release", storeId, articleId, UUID.randomUUID())
                        .header("Authorization", "Bearer " + orderService()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("RESERVATION_NOT_FOUND"));
    }

    private void assertReservationsForbidden(String token) throws Exception {
        UUID reservationId = UUID.randomUUID();
        mvc.perform(json(post(RESERVE_URL, storeId, articleId), reserveBody(UUID.randomUUID(), 4), token))
                .andExpect(status().isForbidden());
        mvc.perform(post(RESERVE_URL + "/{id}/consume", storeId, articleId, reservationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(post(RESERVE_URL + "/{id}/release", storeId, articleId, reservationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(get(STOCK_URL, storeId, articleId))
                .andExpect(jsonPath("$.availableQuantity").value(10))
                .andExpect(jsonPath("$.reservedQuantity").value(0));
    }

    private static String reserveBody(UUID order, int quantity) {
        return "{\"orderId\":\"" + order + "\",\"quantity\":" + quantity + "}";
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body, String token) {
        request.contentType(MediaType.APPLICATION_JSON).content(body);
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    private static String orderService() {
        return token(UUID.randomUUID(), "ORDER_SERVICE");
    }

    private static String merchant(UUID user) {
        return token(user, "MERCHANT");
    }

    private static String token(UUID user, String role) {
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        var claims = JwtClaimsSet.builder().subject(user.toString()).claim("role", role).claim("city", "lille")
                .issuedAt(Instant.now().minusSeconds(60)).expiresAt(Instant.now().plusSeconds(600)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
