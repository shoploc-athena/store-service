package com.shoploc.store.store;

import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.StoreRepository;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.crypto.spec.SecretKeySpec;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.shoploc.store.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GET /api/stores/mine, GET /api/stores/{id} and PUT /api/stores/{id} through the real security chain.
 * The clock is frozen at the stored updated_at: every PUT runs with now() equal to the saved value,
 * so the version check is tested without any help from the clock.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StoreProfileApiTest {
    private static final Instant FROZEN_NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final String SECRET = "test-secret-test-secret-test-secret-test";
    private static final String MINE = "/api/stores/mine";
    private static final String CODE = "$.code";
    private static final String MERCHANT = "MERCHANT";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String UPDATE = """
            {"name":"Le Fournil","description":"Organic bread","address":"3 place du Théâtre, Lille",
             "latitude":50.6372455,"longitude":3.0633328,"pickupExpiryDelayMin":90,"version":0}
            """;
    /** Exactly the profile created in setUp: sending it back changes nothing in memory. */
    private static final String CURRENT_PROFILE = """
            {"name":"Boulangerie","description":"Sourdough bread","address":"12 rue de la Monnaie, Lille",
             "latitude":50.640224,"longitude":3.062451,"pickupExpiryDelayMin":60,"version":0}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StoreRepository stores;
    @Autowired PlatformTransactionManager transactions;

    @TestConfiguration(proxyBeanMethods = false)
    static class FrozenClock {
        @Bean
        @Primary
        Clock frozenClock() {
            return Clock.fixed(FROZEN_NOW, ZoneOffset.UTC);
        }
    }

    private final List<UUID> owners = new ArrayList<>();
    private UUID owner;
    private UUID storeId;
    private String path;

    @BeforeEach
    void setUp() {
        owner = newOwner();
        Store store = new Store(owner, "Boulangerie", "12 rue de la Monnaie, Lille", StoreStatus.ACTIVE, 60);
        store.setDescription("Sourdough bread");
        store.setLatitude(new BigDecimal("50.640224"));
        store.setLongitude(new BigDecimal("3.062451"));
        storeId = stores.saveAndFlush(store).getId();
        jdbc.update("UPDATE store SET updated_at = ? WHERE id = ?", OffsetDateTime.ofInstant(FROZEN_NOW, ZoneOffset.UTC), storeId);
        path = "/api/stores/" + storeId;
    }

    @AfterEach
    void cleanUp() {
        owners.forEach(id -> jdbc.update("DELETE FROM store WHERE owner_id = ?", id));
    }

    // ---- GET /api/stores/mine ----

    @Test
    void merchantReadsHisOwnStore() throws Exception {
        JsonNode store = read(mvc.perform(get(MINE).header("Authorization", bearer(owner, MERCHANT)))
                .andExpect(status().isOk()));

        assertThat(store.path("id").asString()).isEqualTo(storeId.toString());
        assertThat(store.path("ownerId").asString()).isEqualTo(owner.toString());
        assertThat(store.path("name").asString()).isEqualTo("Boulangerie");
        assertThat(store.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(store.path("version").intValue()).isZero();
    }

    @Test
    void mineIsReservedToMerchantsWithAStore() throws Exception {
        mvc.perform(get(MINE).header("Authorization", bearer(newOwner(), MERCHANT)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(CODE).value("STORE_NOT_FOUND"));
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        mvc.perform(get(MINE).header("Authorization", bearer(owner, "CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    // ---- GET /api/stores/{id} ----

    @Test
    void publicPageShowsTheProfileWithoutOwnerStatusOrVersion() throws Exception {
        JsonNode store = read(mvc.perform(get(path)).andExpect(status().isOk()));

        assertThat(store.propertyNames()).containsExactlyInAnyOrder(
                "id", "name", "description", "address", "latitude", "longitude", "pickupExpiryDelayMin");
        assertThat(store.path("latitude").decimalValue()).isEqualByComparingTo("50.640224");
        assertThat(store.path("pickupExpiryDelayMin").intValue()).isEqualTo(60);
        mvc.perform(get("/api/stores/" + UUID.randomUUID())).andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("STORE_NOT_FOUND"));
    }

    @Test
    void disabledStoreIsOnlyVisibleToItsOwner() throws Exception {
        jdbc.update("UPDATE store SET status = 'DISABLED' WHERE id = ?", storeId);

        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization", bearer(newOwner(), MERCHANT))).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization", bearer(newOwner(), "CUSTOMER"))).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization", bearer(owner, MERCHANT))).andExpect(status().isOk());
    }

    // ---- PUT /api/stores/{id} ----

    @Test
    void ownerReplacesTheProfileAndTheVersionIncreases() throws Exception {
        JsonNode first = read(update(owner, UPDATE).andExpect(status().isOk()));

        assertThat(first.path("version").intValue()).isEqualTo(1);
        assertThat(first.path("name").asString()).isEqualTo("Le Fournil");
        assertThat(first.path("description").asString()).isEqualTo("Organic bread");
        assertThat(first.path("address").asString()).isEqualTo("3 place du Théâtre, Lille");
        assertThat(first.path("latitude").decimalValue()).isEqualByComparingTo("50.637246");
        assertThat(first.path("longitude").decimalValue()).isEqualByComparingTo("3.063333");
        assertThat(first.path("pickupExpiryDelayMin").intValue()).isEqualTo(90);

        JsonNode second = read(update(owner, UPDATE.replace("Le Fournil", "Le Fournil 2")
                .replace("\"version\":0", "\"version\":1")).andExpect(status().isOk()));
        assertThat(second.path("version").intValue()).isEqualTo(2);
        assertThat(column("name")).isEqualTo("Le Fournil 2");
    }

    @Test
    void staleVersionGives409AndChangesNothing() throws Exception {
        update(owner, UPDATE).andExpect(status().isOk());

        update(owner, UPDATE.replace("Le Fournil", "Lost change"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(CODE).value("STALE_STORE_VERSION"));
        assertThat(column("name")).isEqualTo("Le Fournil");
        assertThat(column("version")).isEqualTo(1);
    }

    @Test
    void oldProfileSentBackAfterAConcurrentChangeGives409() {
        // Two real transactions, in a fixed order: B reads, A writes and commits, then B writes
        TransactionTemplate requestB = new TransactionTemplate(transactions);
        TransactionTemplate requestA = new TransactionTemplate(transactions);
        requestA.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        requestB.executeWithoutResult(transaction -> {
            stores.findById(storeId).orElseThrow(); // B reads version 0 and keeps it
            requestA.executeWithoutResult(other ->
                    perform(() -> update(owner, UPDATE).andExpect(status().isOk()))); // A commits version 1
            // B sends back exactly the profile it read: nothing is dirty, the row must still be checked
            perform(() -> update(owner, CURRENT_PROFILE).andExpect(status().isConflict())
                    .andExpect(jsonPath(CODE).value("STALE_STORE_VERSION")));
            transaction.setRollbackOnly();
        });

        assertThat(column("name")).isEqualTo("Le Fournil");
        assertThat(column("version")).isEqualTo(1);
    }

    @Test
    void simultaneousUpdatesOfTheSameVersionGiveOne200AndOne409() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        MvcResult changed;
        MvcResult unchanged;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> a = pool.submit(() -> {
                start.await();
                return update(owner, UPDATE).andReturn();
            });
            Future<MvcResult> b = pool.submit(() -> {
                start.await();
                return update(owner, CURRENT_PROFILE).andReturn();
            });
            start.countDown();
            changed = a.get(30, SECONDS);
            unchanged = b.get(30, SECONDS);
        }

        // Whatever the order, exactly one write wins and the store holds its profile
        assertThat(List.of(changed.getResponse().getStatus(), unchanged.getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 409);
        String winner = changed.getResponse().getStatus() == 200 ? "Le Fournil" : "Boulangerie";
        assertThat(column("name")).isEqualTo(winner);
        assertThat(column("version")).isEqualTo(1);
    }

    @Test
    void nullCoordinatesAndDescriptionAreRemoved() throws Exception {
        String body = UPDATE.replace("\"Organic bread\"", "null")
                .replace("50.6372455", "null").replace("3.0633328", "null");

        JsonNode store = read(update(owner, body).andExpect(status().isOk()));

        assertThat(store.path("latitude").isNull()).isTrue();
        assertThat(store.path("longitude").isNull()).isTrue();
        assertThat(store.path("description").isNull()).isTrue();
        Map<String, Object> row = jdbc.queryForMap("SELECT latitude, longitude, description FROM store WHERE id = ?", storeId);
        assertThat(row.values()).containsOnlyNulls();
    }

    @Test
    void ownerAndStatusCannotBeChanged() throws Exception {
        UUID someoneElse = newOwner();
        String body = UPDATE.replace("{", "{\"ownerId\":\"" + someoneElse + "\",\"owner_id\":\"" + someoneElse
                + "\",\"status\":\"DISABLED\",");

        JsonNode store = read(update(owner, body).andExpect(status().isOk()));

        assertThat(store.path("ownerId").asString()).isEqualTo(owner.toString());
        assertThat(store.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(column("owner_id")).isEqualTo(owner);
    }

    @Test
    void rejectsInvalidProfilesWithoutChangingTheStore() throws Exception {
        for (String body : new String[] {
                UPDATE.replace(",\"longitude\":3.0633328", ""),
                UPDATE.replace("3.0633328", "null"),
                UPDATE.replace("50.6372455", "null"),
                UPDATE.replace("50.6372455", "90.5"), UPDATE.replace("50.6372455", "-91"),
                UPDATE.replace("3.0633328", "180.000001"), UPDATE.replace("3.0633328", "-181"),
                UPDATE.replace("Le Fournil", " "), UPDATE.replace("Le Fournil", "n".repeat(151)),
                UPDATE.replace("Organic bread", "d".repeat(2001)),
                UPDATE.replace("3 place du Théâtre, Lille", ""),
                UPDATE.replace("3 place du Théâtre, Lille", "a".repeat(256)),
                UPDATE.replace(",\"pickupExpiryDelayMin\":90", ""),
                UPDATE.replace("\"pickupExpiryDelayMin\":90", "\"pickupExpiryDelayMin\":0"),
                UPDATE.replace(",\"version\":0", ""),
                UPDATE.replace("\"version\":0", "\"version\":-1") }) {
            update(owner, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath(CODE).value("VALIDATION_ERROR"));
        }
        update(owner, UPDATE.replace("\"version\":0", "\"version\":1.5")).andExpect(status().isBadRequest())
                .andExpect(jsonPath(CODE).value("INVALID_BODY"));
        assertThat(column("name")).isEqualTo("Boulangerie");
        assertThat(column("version")).isEqualTo(0);
    }

    @Test
    void onlyTheOwnerCanUpdateTheStore() throws Exception {
        update(newOwner(), UPDATE).andExpect(status().isForbidden())
                .andExpect(jsonPath(CODE).value("FORBIDDEN"));
        mvc.perform(put(path).header("Authorization", bearer(owner, "CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON).content(UPDATE)).andExpect(status().isForbidden());
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(UPDATE))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/stores/" + UUID.randomUUID()).header("Authorization", bearer(owner, MERCHANT))
                .contentType(MediaType.APPLICATION_JSON).content(UPDATE))
                .andExpect(status().isNotFound()).andExpect(jsonPath(CODE).value("STORE_NOT_FOUND"));
        assertThat(column("name")).isEqualTo("Boulangerie");
    }

    @Test
    void documentsTheProfileEndpointsInOpenApi() throws Exception {
        JsonNode docs = read(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));

        JsonNode paths = docs.path("paths");
        assertThat(paths.path(MINE).has("get")).isTrue();
        assertThat(paths.path("/api/stores/{id}").path("get").path("responses").propertyNames()).contains("200", "404");
        assertThat(paths.path("/api/stores/{id}").path("put").path("responses").propertyNames())
                .contains("200", "400", "401", "403", "404", "409");
        JsonNode schemas = docs.path("components").path("schemas");
        assertThat(schemas.path("UpdateStoreRequest").path("required").toString())
                .contains("name", "address", "pickupExpiryDelayMin", "version");
        assertThat(schemas.path("UpdateStoreRequest").path("properties").propertyNames())
                .doesNotContain("coordinatesComplete", "ownerId", "status");
        assertThat(schemas.path("PublicStoreResponse").path("properties").propertyNames())
                .doesNotContain("ownerId", "status", "version");
    }

    private UUID newOwner() {
        UUID id = UUID.randomUUID();
        owners.add(id);
        return id;
    }

    private ResultActions update(UUID user, String body) throws Exception {
        return mvc.perform(put(path).header("Authorization", bearer(user, MERCHANT))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** MockMvc throws checked exceptions, which a transaction callback cannot. */
    private static void perform(MockMvcCall call) {
        try {
            call.run();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private interface MockMvcCall {
        void run() throws Exception;
    }

    private Object column(String name) {
        return jdbc.queryForObject("SELECT " + name + " FROM store WHERE id = ?", Object.class, storeId);
    }

    private static JsonNode read(ResultActions result) throws Exception {
        return JSON.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String bearer(UUID user, String role) {
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var claims = JwtClaimsSet.builder().subject(user.toString()).claim("role", role).claim("city", "lille")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
        return "Bearer " + new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
