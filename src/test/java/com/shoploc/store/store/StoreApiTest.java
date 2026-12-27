package com.shoploc.store.store;

import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.service.StoreService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shoploc.store.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** POST /api/stores through the real security chain and a PostgreSQL database. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StoreApiTest {
    private static final String SECRET = "test-secret-test-secret-test-secret-test";
    private static final String STORES = "/api/stores";
    private static final String CODE = "$.code";
    private static final String MERCHANT = "MERCHANT";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String VALID = """
            {"name":"Boulangerie du Vieux-Lille","description":"Sourdough bread",
             "address":"12 rue de la Monnaie, 59000 Lille",
             "latitude":50.6402237,"longitude":3.0624512,"pickupExpiryDelayMin":45}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean StoreRepository stores;

    private final List<UUID> owners = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        owners.forEach(owner -> jdbc.update("DELETE FROM store WHERE owner_id = ?", owner));
    }

    @Test
    void merchantCreatesActiveStoreWithRoundedCoordinates() throws Exception {
        UUID owner = newOwner();

        JsonNode store = created(create(owner, VALID));

        String id = store.path("id").asString();
        assertThat(store.path("version").intValue()).isZero();
        assertThat(store.path("ownerId").asString()).isEqualTo(owner.toString());
        assertThat(store.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(store.path("name").asString()).isEqualTo("Boulangerie du Vieux-Lille");
        assertThat(store.path("description").asString()).isEqualTo("Sourdough bread");
        assertThat(store.path("address").asString()).isEqualTo("12 rue de la Monnaie, 59000 Lille");
        assertThat(store.path("pickupExpiryDelayMin").intValue()).isEqualTo(45);
        assertThat(store.path("latitude").decimalValue()).isEqualByComparingTo("50.640224");
        assertThat(store.path("longitude").decimalValue()).isEqualByComparingTo("3.062451");

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT owner_id, status, latitude, longitude FROM store WHERE id = ?::uuid", id);
        assertThat(row).containsEntry("owner_id", owner).containsEntry("status", "ACTIVE")
                .containsEntry("latitude", new BigDecimal("50.640224"))
                .containsEntry("longitude", new BigDecimal("3.062451"));
    }

    @Test
    void ownerAndStatusAlwaysComeFromTheToken() throws Exception {
        UUID owner = newOwner();
        UUID someoneElse = newOwner();
        String body = VALID.replace("{", "{\"ownerId\":\"" + someoneElse + "\",\"owner_id\":\"" + someoneElse
                + "\",\"status\":\"DISABLED\",\"version\":7,");

        JsonNode store = created(create(owner, body));

        assertThat(store.path("ownerId").asString()).isEqualTo(owner.toString());
        assertThat(store.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(store.path("version").intValue()).isZero();
        assertThat(stores.existsByOwnerId(someoneElse)).isFalse();
    }

    @Test
    void storeWithoutCoordinatesUsesDefaultPickupDelay() throws Exception {
        JsonNode store = created(create(newOwner(), "{\"name\":\"Shop\",\"address\":\"Lille\"}"));

        assertThat(store.path("latitude").isNull()).isTrue();
        assertThat(store.path("longitude").isNull()).isTrue();
        assertThat(store.path("description").isNull()).isTrue();
        assertThat(store.path("pickupExpiryDelayMin").intValue()).isEqualTo(StoreService.DEFAULT_PICKUP_EXPIRY_DELAY_MIN);
    }

    @Test
    void acceptsValuesAtTheLimits() throws Exception {
        for (String body : new String[] {
                withCoordinates("90", "180"), withCoordinates("-90", "-180"), withCoordinates("0", "0"),
                "{\"name\":\"" + "n".repeat(150) + "\",\"description\":\"" + "d".repeat(2000)
                        + "\",\"address\":\"" + "a".repeat(255) + "\",\"pickupExpiryDelayMin\":1}" }) {
            created(create(newOwner(), body));
        }
    }

    @Test
    void rejectsInvalidStoresWithoutCreatingAnything() throws Exception {
        UUID owner = newOwner();
        String[] invalidBodies = {
                VALID.replace(",\"longitude\":3.0624512", ""),
                VALID.replace("\"latitude\":50.6402237,", ""),
                withCoordinates("90.000001", "0"), withCoordinates("-90.5", "0"),
                withCoordinates("0", "180.000001"), withCoordinates("0", "-181"),
                VALID.replace("\"name\":\"Boulangerie du Vieux-Lille\",", ""),
                VALID.replace("Boulangerie du Vieux-Lille", ""),
                VALID.replace("Boulangerie du Vieux-Lille", "   "),
                VALID.replace("Boulangerie du Vieux-Lille", "n".repeat(151)),
                VALID.replace("Sourdough bread", "d".repeat(2001)),
                VALID.replace("\"address\":\"12 rue de la Monnaie, 59000 Lille\",", ""),
                VALID.replace("12 rue de la Monnaie, 59000 Lille", ""),
                VALID.replace("12 rue de la Monnaie, 59000 Lille", "a".repeat(256)),
                VALID.replace("\"pickupExpiryDelayMin\":45", "\"pickupExpiryDelayMin\":0"),
                VALID.replace("\"pickupExpiryDelayMin\":45", "\"pickupExpiryDelayMin\":-5") };
        for (String body : invalidBodies) {
            create(owner, body).andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath(CODE).value("VALIDATION_ERROR"));
        }
        create(owner, VALID.replace(",\"longitude\":3.0624512", ""))
                .andExpect(jsonPath("$.errors[0].field").value("coordinatesComplete"));

        for (String body : new String[] {
                VALID.replace("50.6402237", "\"north\""),
                VALID.replace("\"pickupExpiryDelayMin\":45", "\"pickupExpiryDelayMin\":1.5"),
                "{\"name\":" }) {
            create(owner, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath(CODE).value("INVALID_BODY"));
        }
        assertThat(stores.existsByOwnerId(owner)).isFalse();
    }

    @Test
    void secondStoreOfTheSameMerchantGives409() throws Exception {
        UUID owner = newOwner();
        created(create(owner, VALID));

        create(owner, VALID.replace("Boulangerie du Vieux-Lille", "Second shop"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(CODE).value("STORE_ALREADY_EXISTS"));
        assertThat(storeCount(owner)).isEqualTo(1);
    }

    @Test
    void databaseRefusesASecondStoreCreatedAtTheSameTime() throws Exception {
        UUID owner = newOwner();
        created(create(owner, VALID));
        // Simulates a second request that passed the existence check before the first one was saved
        doReturn(false).when(stores).existsByOwnerId(owner);

        create(owner, VALID).andExpect(status().isConflict())
                .andExpect(jsonPath(CODE).value("STORE_ALREADY_EXISTS"));
        assertThat(storeCount(owner)).isEqualTo(1);
    }

    @Test
    void onlyAuthenticatedMerchantsCanCreateAStore() throws Exception {
        UUID user = newOwner();
        mvc.perform(post(STORES).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath(CODE).value("UNAUTHORIZED"));
        for (String invalid : new String[] {
                token(user, MERCHANT, "lille", Instant.now().minusSeconds(3600)),
                token(user, MERCHANT, "paris", Instant.now().plusSeconds(600)) }) {
            send(invalid, VALID).andExpect(status().isUnauthorized());
        }
        for (String role : new String[] {"CUSTOMER", "ASSOCIATION", "CITY_HALL"}) {
            send(token(user, role, "lille", Instant.now().plusSeconds(600)), VALID)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(CODE).value("FORBIDDEN"));
        }
        assertThat(stores.existsByOwnerId(user)).isFalse();
    }

    @Test
    void documentsTheEndpointInOpenApi() throws Exception {
        var result = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        JsonNode docs = JSON.readTree(result.getResponse().getContentAsString());

        JsonNode operation = docs.path("paths").path(STORES).path("post");
        assertThat(operation.path("responses").propertyNames()).contains("201", "400", "401", "403", "409");
        assertThat(operation.path("security").toString()).contains("bearerAuth");
        JsonNode schema = docs.path("components").path("schemas").path("CreateStoreRequest");
        assertThat(schema.path("required").toString()).contains("name", "address");
        assertThat(schema.path("properties").path("name").path("maxLength").intValue()).isEqualTo(150);
        assertThat(schema.path("properties").propertyNames())
                .contains("latitude", "longitude", "pickupExpiryDelayMin")
                .doesNotContain("coordinatesComplete", "ownerId", "status");
    }

    private UUID newOwner() {
        UUID owner = UUID.randomUUID();
        owners.add(owner);
        return owner;
    }

    private ResultActions create(UUID owner, String body) throws Exception {
        return send(token(owner, MERCHANT, "lille", Instant.now().plusSeconds(600)), body);
    }

    private ResultActions send(String token, String body) throws Exception {
        return mvc.perform(post(STORES).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static JsonNode created(ResultActions result) throws Exception {
        String body = result.andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode store = JSON.readTree(body);
        result.andExpect(header().string("Location", "http://localhost/api/stores/" + store.path("id").asString()));
        return store;
    }

    private int storeCount(UUID owner) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM store WHERE owner_id = ?", Integer.class, owner);
    }

    private static String withCoordinates(String latitude, String longitude) {
        return "{\"name\":\"Shop\",\"address\":\"Lille\",\"latitude\":" + latitude + ",\"longitude\":" + longitude + "}";
    }

    private static String token(UUID user, String role, String city, Instant expires) {
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var claims = JwtClaimsSet.builder().subject(user.toString()).claim("role", role).claim("city", city)
                .issuedAt(Instant.now().minusSeconds(7200)).expiresAt(expires).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
