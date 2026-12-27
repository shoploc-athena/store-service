package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.ReservationStatus;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.StockReservation;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StockReservationRepository;
import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.service.StockService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;

/** POST /internal/stock-reservations and /{orderId}/release, through HTTP with a real database. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InternalReservationApiTest {

    private static final String KEY = "test-internal-key-test-internal-key-test";
    private static final String HEADER = "X-Internal-Api-Key";
    private static final String URL = "/internal/stock-reservations";
    private static final String RELEASE_URL = URL + "/{orderId}/release";
    private static final String CODE = "$.code";

    @Autowired MockMvc mvc;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockRepository stocks;
    @Autowired StockReservationRepository reservations;
    @Autowired StockService stockService;

    private UUID storeId;
    private UUID flour;
    private UUID sugar;
    private UUID salt;

    @BeforeEach
    void setUp() {
        storeId = stores.saveAndFlush(new Store(UUID.randomUUID(), "Internal API store", "Address",
                StoreStatus.ACTIVE, 30)).getId();
        flour = product("Flour", 5);
        sugar = product("Sugar", 2);
        salt = product("Salt", 0);
    }

    // ---- reserve ----

    @Test
    void validReservationLowersAvailableStockAndCreatesOneReservedLinePerArticle() throws Exception {
        UUID order = UUID.randomUUID();

        reserve(body(order, line(flour, 2), line(sugar, 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(order.toString()))
                .andExpect(jsonPath("$.reservations.length()").value(2))
                .andExpect(jsonPath("$.reservations[0].status").value("RESERVED"))
                .andExpect(jsonPath("$.reservations[1].status").value("RESERVED"));

        assertStock(flour, 3, 2);
        assertStock(sugar, 1, 1);
        assertThat(reservations.findByOrderId(order))
                .extracting(StockReservation::getStatus)
                .containsOnly(ReservationStatus.RESERVED)
                .hasSize(2);
    }

    @Test
    void replayingTheSameCallReturns200AndChangesNeitherStockNorLines() throws Exception {
        UUID order = UUID.randomUUID();
        String first = reserve(body(order, line(flour, 2), line(sugar, 1)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        // Same call, lines in another order: still the same reservation
        String replay = reserve(body(order, line(sugar, 1), line(flour, 2)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(replay, "$.reservations[*].id"))
                .isEqualTo(JsonPath.<List<String>>read(first, "$.reservations[*].id"));
        assertStock(flour, 3, 2);
        assertStock(sugar, 1, 1);
        assertThat(reservations.findByOrderId(order)).hasSize(2);
    }

    @Test
    void replayStillReturns200WhenTheStockIsNowEmpty() throws Exception {
        UUID order = UUID.randomUUID();
        reserve(body(order, line(sugar, 2))).andExpect(status().isCreated());

        reserve(body(order, line(sugar, 2))).andExpect(status().isOk());

        assertStock(sugar, 0, 2);
    }

    @Test
    void outOfStockGives409WithTheArticlesAndReservesNothing() throws Exception {
        UUID order = UUID.randomUUID();

        reserve(body(order, line(flour, 1), line(sugar, 3), line(salt, 1)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(CODE).value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.articles.length()").value(2))
                .andExpect(jsonPath("$.articles[?(@.articleId == '" + sugar + "')].requested").value(3))
                .andExpect(jsonPath("$.articles[?(@.articleId == '" + sugar + "')].available").value(2))
                .andExpect(jsonPath("$.articles[?(@.articleId == '" + salt + "')].available").value(0));

        assertStock(flour, 5, 0);
        assertStock(sugar, 2, 0);
        assertThat(reservations.findByOrderId(order)).isEmpty();
    }

    @Test
    void unknownArticleGives404AndReservesNothing() throws Exception {
        UUID order = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();

        reserve(body(order, line(flour, 1), line(unknown, 1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("ARTICLE_NOT_FOUND"))
                .andExpect(jsonPath("$.articles[0].articleId").value(unknown.toString()));

        assertStock(flour, 5, 0);
        assertThat(reservations.findByOrderId(order)).isEmpty();
    }

    @Test
    void quantityThatIsNotStrictlyPositiveGives400() throws Exception {
        for (int quantity : new int[] {0, -1}) {
            reserve(body(UUID.randomUUID(), line(flour, quantity)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath(CODE).value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors[0].field").value("lines[0].quantity"));
        }
        assertStock(flour, 5, 0);
    }

    @Test
    void invalidBodiesGive400() throws Exception {
        reserve("{\"lines\":[" + line(flour, 1) + "]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("VALIDATION_ERROR"));
        reserve("{\"orderId\":\"" + UUID.randomUUID() + "\",\"lines\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("VALIDATION_ERROR"));
        reserve("{\"orderId\":\"" + UUID.randomUUID() + "\",\"lines\":[{\"articleId\":\"" + flour
                + "\",\"quantity\":1.5}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("INVALID_BODY"));
        reserve(body(UUID.randomUUID(), line(flour, 1), line(flour, 2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("DUPLICATE_ARTICLE"))
                .andExpect(jsonPath("$.articles[0].articleId").value(flour.toString()));
        assertStock(flour, 5, 0);
    }

    @Test
    void serviceArticleGives409AndReservesNothing() throws Exception {
        UUID repair = articles.saveAndFlush(new Article(storeId, "Repair", 500L, ArticleType.SERVICE)).getId();
        UUID order = UUID.randomUUID();

        reserve(body(order, line(flour, 1), line(repair, 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("NOT_A_PRODUCT"))
                .andExpect(jsonPath("$.articles[0].articleId").value(repair.toString()));

        assertStock(flour, 5, 0);
        assertThat(reservations.findByOrderId(order)).isEmpty();
    }

    @Test
    void sameOrderWithOtherLinesGives409() throws Exception {
        UUID order = UUID.randomUUID();
        reserve(body(order, line(flour, 2))).andExpect(status().isCreated());

        reserve(body(order, line(flour, 3))).andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("RESERVATION_MISMATCH"));
        reserve(body(order, line(flour, 2), line(sugar, 1))).andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("RESERVATION_MISMATCH"));

        assertStock(flour, 3, 2);
        assertStock(sugar, 2, 0);
    }

    // ---- release ----

    @Test
    void releasePutsTheQuantityBackOnSaleAndASecondReleaseChangesNothing() throws Exception {
        UUID order = UUID.randomUUID();
        reserve(body(order, line(flour, 2), line(sugar, 2))).andExpect(status().isCreated());
        assertStock(sugar, 0, 2);

        release(order)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(order.toString()))
                .andExpect(jsonPath("$.reservations[0].status").value("RELEASED"))
                .andExpect(jsonPath("$.reservations[1].status").value("RELEASED"));
        assertStock(flour, 5, 0);
        assertStock(sugar, 2, 0);

        release(order)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservations[0].status").value("RELEASED"));
        assertStock(flour, 5, 0);
        assertStock(sugar, 2, 0);
        assertThat(reservations.findByOrderId(order)).hasSize(2);
    }

    @Test
    void releaseOfAConsumedReservationGives409AndChangesNothing() throws Exception {
        UUID order = UUID.randomUUID();
        reserve(body(order, line(flour, 2), line(sugar, 1))).andExpect(status().isCreated());
        StockReservation picked = reservations.findByOrderIdAndArticleId(order, flour).orElseThrow();
        stockService.consume(storeId, flour, picked.getId());

        release(order)
                .andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("INVALID_RESERVATION_STATE"));

        assertStock(flour, 3, 0);
        assertStock(sugar, 1, 1);
    }

    @Test
    void releaseOfAnOrderWithoutReservationGives404() throws Exception {
        release(UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("RESERVATION_NOT_FOUND"));
        mvc.perform(post(RELEASE_URL, "not-a-uuid").header(HEADER, KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("INVALID_BODY"));
    }

    // ---- internal key ----

    @Test
    void callWithoutTheInternalKeyGets401AndReservesNothing() throws Exception {
        UUID order = UUID.randomUUID();
        String body = body(order, line(flour, 1));

        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(CODE).value("UNAUTHORIZED"));
        mvc.perform(post(URL).header(HEADER, "wrong-key").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        // A user token is not an internal key, even with the ORDER_SERVICE role
        mvc.perform(post(URL).header("Authorization", "Bearer " + userToken("ORDER_SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(RELEASE_URL, order)).andExpect(status().isUnauthorized());

        assertStock(flour, 5, 0);
        assertThat(reservations.findByOrderId(order)).isEmpty();
    }

    // ---- OpenAPI contract (used by order-service for its WireMock tests) ----

    @Test
    void documentsTheInternalRoutesInOpenApi() throws Exception {
        String docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<java.util.Map<String, Object>>read(docs, "$.paths['" + URL + "'].post.responses"))
                .containsKeys("200", "201", "400", "401", "404", "409");
        assertThat(JsonPath.<java.util.Map<String, Object>>read(docs,
                "$.paths['" + URL + "/{orderId}/release'].post.responses"))
                .containsKeys("200", "401", "404", "409");
        assertThat(JsonPath.<String>read(docs, "$.components.securitySchemes.internalApiKey.type")).isEqualTo("apiKey");
        assertThat(JsonPath.<String>read(docs, "$.components.securitySchemes.internalApiKey.in")).isEqualTo("header");
        assertThat(JsonPath.<String>read(docs, "$.components.securitySchemes.internalApiKey.name")).isEqualTo(HEADER);
        assertThat(JsonPath.<List<String>>read(docs, "$.components.schemas.ReserveRequest.required"))
                .contains("orderId", "lines");
    }

    // ---- helpers ----

    private ResultActions reserve(String body) throws Exception {
        return mvc.perform(post(URL).header(HEADER, KEY).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions release(UUID order) throws Exception {
        return mvc.perform(post(RELEASE_URL, order).header(HEADER, KEY));
    }

    private void assertStock(UUID articleId, int available, int reserved) {
        Stock stock = stocks.findById(articleId).orElseThrow();
        assertThat(stock.getAvailableQuantity()).as("available").isEqualTo(available);
        assertThat(stock.getReservedQuantity()).as("reserved").isEqualTo(reserved);
    }

    private UUID product(String name, int quantity) {
        UUID id = articles.saveAndFlush(new Article(storeId, name, 100L, ArticleType.PRODUCT)).getId();
        Stock stock = new Stock(id);
        stock.setAvailableQuantity(quantity);
        stocks.saveAndFlush(stock);
        return id;
    }

    private static String body(UUID order, String... lines) {
        return "{\"orderId\":\"" + order + "\",\"lines\":[" + String.join(",", lines) + "]}";
    }

    private static String line(UUID articleId, int quantity) {
        return "{\"articleId\":\"" + articleId + "\",\"quantity\":" + quantity + "}";
    }

    private static String userToken(String role) {
        var key = new SecretKeySpec("test-secret-test-secret-test-secret-test".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256");
        var claims = JwtClaimsSet.builder().subject(UUID.randomUUID().toString()).claim("role", role)
                .claim("city", "lille").issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(600)).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
