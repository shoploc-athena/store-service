package com.shoploc.store.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shoploc.store.config.OpenApiConfig;
import com.shoploc.store.config.SecurityConfig;
import com.shoploc.store.controller.ApiExceptionHandler;
import com.shoploc.store.controller.InternalReservationController;
import com.shoploc.store.controller.ProductController;
import com.shoploc.store.controller.StoreController;
import com.shoploc.store.dto.CatalogArticle;
import com.shoploc.store.dto.PublicStoreResponse;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.exception.StockException;
import com.shoploc.store.exception.StoreNotFoundException;
import com.shoploc.store.security.ProblemJsonHandlers;
import com.shoploc.store.service.CatalogService;
import com.shoploc.store.service.OrderReservationService;
import com.shoploc.store.service.StoreService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Real controllers, validation, JSON and security; service storage is mocked. No database is needed. */
@SpringBootTest(classes = {OrderServiceContractTest.ContractConfiguration.class, ProductController.class})
@AutoConfigureMockMvc
class OrderServiceContractTest {

    static final UUID STORE = UUID.fromString("10000000-0000-0000-0000-000000000001");
    static final UUID ARTICLE = UUID.fromString("20000000-0000-0000-0000-000000000001");
    static final UUID ORDER = UUID.fromString("30000000-0000-0000-0000-000000000001");
    static final String KEY = "test-internal-key-test-internal-key-test";
    static final String RESERVE = "/internal/stock-reservations";
    static final String RELEASE = RESERVE + "/" + ORDER + "/release";
    static final String REQUEST = """
            {"orderId":"%s","lines":[{"articleId":"%s","quantity":2}]}
            """.formatted(ORDER, ARTICLE).strip();
    private static final JsonMapper JSON = new JsonMapper();

    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
            "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"})
    @Import({StoreController.class, InternalReservationController.class,
            ApiExceptionHandler.class, ApiExceptionHandler.InternalReservationErrors.class,
            SecurityConfig.class, ProblemJsonHandlers.class, OpenApiConfig.class})
    static class ContractConfiguration {
    }

    @Autowired MockMvc mvc;
    @MockitoBean CatalogService catalogue;
    @MockitoBean StoreService stores;
    @MockitoBean OrderReservationService reservations;

    @Test
    void exportTheContractsConsumedByOrderService() throws Exception {
        List<Exchange> exchanges = new ArrayList<>();
        when(stores.publicProfile(STORE, null))
                .thenReturn(new PublicStoreResponse(STORE, "Bakery", null, "Lille", null, null, 30));
        exchanges.add(exchange("store", "GET", "/api/stores/" + STORE, null, 200));
        when(stores.publicProfile(STORE, null)).thenThrow(new StoreNotFoundException(STORE));
        exchanges.add(exchange("store-not-found", "GET", "/api/stores/" + STORE, null, 404));

        when(catalogue.list(STORE, 0, 100)).thenReturn(new PageImpl<>(List.of(
                new CatalogArticle(ARTICLE, STORE, "Bakery", "Bread", null, 250L,
                        ArticleType.PRODUCT, true, List.of())),
                PageRequest.of(0, 100), 1));
        exchanges.add(exchange("catalogue", "GET", "/api/products?storeId=" + STORE + "&page=0&size=100", null, 200));
        verify(catalogue).list(STORE, 0, 100);

        var result = new OrderReservationService.OrderReservations(ORDER, List.of());
        var lines = List.of(new OrderReservationService.Line(ARTICLE, 2));
        when(reservations.reserve(ORDER, lines)).thenReturn(new OrderReservationService.Result(true, result));
        exchanges.add(exchange("reserve-created", "POST", RESERVE, REQUEST, 201));
        when(reservations.reserve(ORDER, lines)).thenReturn(new OrderReservationService.Result(false, result));
        exchanges.add(exchange("reserve-replayed", "POST", RESERVE, REQUEST, 200));
        when(reservations.reserve(ORDER, lines)).thenThrow(StockException.insufficientForOrder(
                List.of(new StockException.Shortage(ARTICLE, 2, 1))));
        exchanges.add(exchange("insufficient-stock", "POST", RESERVE, REQUEST, 409));
        doThrow(StockException.articlesNotFound(List.of(ARTICLE))).when(reservations).reserve(ORDER, lines);
        exchanges.add(exchange("article-not-found", "POST", RESERVE, REQUEST, 404));
        exchanges.add(exchange("invalid-request", "POST", RESERVE,
                REQUEST.replace("\"quantity\":2", "\"quantity\":0"), 400));

        when(reservations.release(ORDER)).thenReturn(result);
        exchanges.add(exchange("release", "POST", RELEASE, null, 200));
        when(reservations.release(ORDER)).thenThrow(StockException.orderReservationsNotFound(ORDER));
        exchanges.add(exchange("release-not-found", "POST", RELEASE, null, 404));
        doThrow(StockException.invalidTransition("CONSUMED", "RELEASED")).when(reservations).release(ORDER);
        exchanges.add(exchange("release-conflict", "POST", RELEASE, null, 409));

        mvc.perform(post(RESERVE).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(RESERVE).header("Authorization", "Bearer not-an-internal-key")
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/stores/mine").header("X-Internal-Api-Key", KEY))
                .andExpect(status().isUnauthorized());

        JsonNode openapi = JSON.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(openapi.at("/paths/~1api~1products/get").isMissingNode()).isFalse();
        assertThat(openapi.at("/paths/~1api~1stores~1{id}/get").isMissingNode()).isFalse();
        assertThat(openapi.at("/paths/~1internal~1stock-reservations/post/responses").propertyNames())
                .contains("200", "201", "400", "401", "404", "409");
        assertThat(openapi.at("/components/securitySchemes/internalApiKey/name").asString())
                .isEqualTo("X-Internal-Api-Key");
        assertConsumedSchemas(openapi);
        ((ObjectNode) openapi.get("paths")).retain("/api/products", "/api/stores/{id}",
                RESERVE, RESERVE + "/{orderId}/release");
        ((ObjectNode) openapi.at("/paths/~1api~1stores~1{id}")).retain("get");
        ((ObjectNode) openapi.at("/components/schemas")).retain("PublicStoreResponse", "PageCatalogArticle",
                "CatalogArticle", "Image", "PageableObject", "SortObject", "ReserveRequest", "ReservationLine",
                "OrderReservations", "Reservation", "ProblemDetail");
        assertReferencesResolve(openapi, openapi);
        Path output = Path.of("target", "contracts", "store-service.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output, JSON.writerWithDefaultPrettyPrinter()
                .writeValueAsString(new Contract(openapi, exchanges)));
    }

    @Test
    void aValidUserJwtCannotReplaceTheInternalKey() throws Exception {
        var claims = JwtClaimsSet.builder().subject(STORE.toString()).claim("city", "lille")
                .claim("role", "CUSTOMER").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
        var key = new SecretKeySpec("test-secret-test-secret-test-secret-test".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256");
        String token = new NimbusJwtEncoder(new ImmutableSecret<>(key)).encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        mvc.perform(post(RESERVE).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post(RESERVE).header("X-Internal-Api-Key", "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post(RESERVE).header("X-Internal-Api-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST.replace("\"quantity\":2", "\"quantity\":1.5")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_BODY"));
    }

    private static void assertConsumedSchemas(JsonNode docs) {
        for (String schema : List.of("PublicStoreResponse", "CatalogArticle")) {
            assertField(docs, schema, "id", "string", "uuid");
            assertField(docs, schema, "name", "string", null);
        }
        assertField(docs, "CatalogArticle", "priceCents", "integer", "int64");
        assertField(docs, "CatalogArticle", "type", "string", null);
        assertField(docs, "CatalogArticle", "inStock", "boolean", null);
        assertThat(docs.at("/components/schemas/CatalogArticle/properties/type/enum").valueStream()
                .map(JsonNode::asString).toList()).containsExactly("PRODUCT", "SERVICE");
        assertThat(docs.at("/components/schemas/PageCatalogArticle/properties/content/items/$ref").asString())
                .isEqualTo("#/components/schemas/CatalogArticle");
        assertField(docs, "ReserveRequest", "orderId", "string", "uuid");
        assertThat(docs.at("/components/schemas/ReserveRequest/required").valueStream()
                .map(JsonNode::asString).toList()).containsExactlyInAnyOrder("orderId", "lines");
        assertThat(docs.at("/components/schemas/ReserveRequest/properties/lines/items/$ref").asString())
                .isEqualTo("#/components/schemas/ReservationLine");
        assertThat(docs.at("/components/schemas/ReserveRequest/properties/lines/maxItems").asInt()).isEqualTo(100);
        assertField(docs, "ReservationLine", "articleId", "string", "uuid");
        assertField(docs, "ReservationLine", "quantity", "integer", "int32");
        JsonNode quantityMinimum = docs.at(
                "/components/schemas/ReservationLine/properties/quantity/exclusiveMinimum");
        assertThat(quantityMinimum.isNumber()).as("quantity exclusiveMinimum is present").isTrue();
        assertThat(quantityMinimum.asInt()).as("quantity exclusiveMinimum").isZero();
        for (var entry : Map.of("type", "apiKey", "in", "header", "name", "X-Internal-Api-Key").entrySet()) {
            assertThat(docs.at("/components/securitySchemes/internalApiKey/" + entry.getKey()).asString())
                    .isEqualTo(entry.getValue());
        }
    }

    private static void assertField(JsonNode docs, String schema, String field, String type, String format) {
        JsonNode property = docs.at("/components/schemas/" + schema + "/properties/" + field);
        assertThat(property.path("type").asString()).as("%s.%s type", schema, field).isEqualTo(type);
        if (format != null) {
            assertThat(property.path("format").asString()).as("%s.%s format", schema, field).isEqualTo(format);
        }
    }

    private static void assertReferencesResolve(JsonNode docs, JsonNode node) {
        if (node.isObject() && node.has("$ref")) {
            String reference = node.get("$ref").asString();
            assertThat(reference).startsWith("#/");
            assertThat(docs.at(reference.substring(1)).isMissingNode()).as(reference).isFalse();
        }
        if (node.isObject() || node.isArray()) {
            node.valueStream().forEach(child -> assertReferencesResolve(docs, child));
        }
    }

    private Exchange exchange(String name, String method, String path, String body, int expected) throws Exception {
        MockHttpServletRequestBuilder request = method.equals("GET") ? get(path) : post(path);
        if (path.startsWith("/internal/")) request.header("X-Internal-Api-Key", KEY);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        assertThat(response.getContentType()).startsWith(expected >= 400
                ? "application/problem+json" : "application/json");
        JsonNode responseBody = JSON.readTree(response.getContentAsString());
        String code = switch (name) {
            case "store-not-found" -> "STORE_NOT_FOUND";
            case "insufficient-stock" -> "INSUFFICIENT_STOCK";
            case "article-not-found" -> "ARTICLE_NOT_FOUND";
            case "invalid-request" -> "VALIDATION_ERROR";
            case "release-not-found" -> "RESERVATION_NOT_FOUND";
            case "release-conflict" -> "INVALID_RESERVATION_STATE";
            default -> null;
        };
        if (code != null) assertThat(responseBody.path("code").asString()).as(name).isEqualTo(code);
        if (name.equals("insufficient-stock") || name.equals("article-not-found")) {
            assertThat(responseBody.at("/articles/0/articleId").asString()).isEqualTo(ARTICLE.toString());
        }
        return new Exchange(name, method, path, body, expected, response.getContentType(), responseBody);
    }

    record Contract(JsonNode openapi, List<Exchange> exchanges) {
    }

    record Exchange(String name, String method, String path, String requestBody,
                    int status, String contentType, JsonNode responseBody) {
    }
}
