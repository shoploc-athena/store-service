package com.shoploc.store.store;

import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreOpeningHours;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.StoreOpeningHoursRepository;
import com.shoploc.store.repository.StoreRepository;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** GET and PUT /api/stores/{id}/opening-hours through the real security chain and database. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpeningHoursApiTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-test";
    private static final String URL = "/api/stores/{id}/opening-hours";
    private static final String MERCHANT = "MERCHANT";
    private static final String AUTHORIZATION = "Authorization";
    private static final String CODE = "$.code";
    /** Monday morning and afternoon, Saturday morning: the week saved before each test. */
    private static final String SAVED_WEEK = """
            [{"dayOfWeek":1,"openTime":"14:00","closeTime":"19:00"},
             {"dayOfWeek":6,"openTime":"09:00","closeTime":"12:30"},
             {"dayOfWeek":1,"openTime":"09:00","closeTime":"12:00"}]
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StoreRepository stores;
    @Autowired StoreOpeningHoursRepository hours;

    private final List<UUID> owners = new ArrayList<>();
    private UUID owner;
    private UUID storeId;

    @BeforeEach
    void setUp() throws Exception {
        owner = newOwner();
        storeId = stores.saveAndFlush(new Store(owner, "Boulangerie", "12 rue de la Monnaie, Lille", StoreStatus.ACTIVE, 60))
                .getId();
        replace(owner, SAVED_WEEK).andExpect(status().isOk());
    }

    @AfterEach
    void cleanUp() {
        // The opening hours are removed with their store (ON DELETE CASCADE)
        owners.forEach(id -> jdbc.update("DELETE FROM store WHERE owner_id = ?", id));
    }

    // ---- GET ----

    @Test
    void anyoneReadsTheWeekSortedByDayThenOpeningTime() throws Exception {
        mvc.perform(get(URL, storeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].dayOfWeek").value(1))
                .andExpect(jsonPath("$[0].openTime").value("09:00"))
                .andExpect(jsonPath("$[0].closeTime").value("12:00"))
                .andExpect(jsonPath("$[1].openTime").value("14:00"))
                .andExpect(jsonPath("$[2].dayOfWeek").value(6))
                .andExpect(jsonPath("$[2].closeTime").value("12:30"));
    }

    @Test
    void customerTokenAlsoReads() throws Exception {
        mvc.perform(get(URL, storeId).header(AUTHORIZATION, bearer(UUID.randomUUID(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void unknownStoreIsNotFound() throws Exception {
        mvc.perform(get(URL, UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("STORE_NOT_FOUND"));
    }

    @Test
    void disabledStoreIsOnlyVisibleToItsOwner() throws Exception {
        jdbc.update("UPDATE store SET status = 'DISABLED' WHERE id = ?", storeId);

        mvc.perform(get(URL, storeId)).andExpect(status().isNotFound());
        mvc.perform(get(URL, storeId).header(AUTHORIZATION, bearer(newOwner(), MERCHANT))).andExpect(status().isNotFound());
        mvc.perform(get(URL, storeId).header(AUTHORIZATION, bearer(owner, MERCHANT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    // ---- PUT ----

    @Test
    void ownerReplacesTheWholeWeek() throws Exception {
        replace(owner, """
                [{"dayOfWeek":3,"openTime":"16:00","closeTime":"18:00"},
                 {"dayOfWeek":3,"openTime":"08:00","closeTime":"12:00"},
                 {"dayOfWeek":3,"openTime":"12:00","closeTime":"14:00"},
                 {"dayOfWeek":2,"openTime":"10:00","closeTime":"19:00"}]
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].dayOfWeek").value(2))
                .andExpect(jsonPath("$[1].openTime").value("08:00"))
                .andExpect(jsonPath("$[2].openTime").value("12:00"))
                .andExpect(jsonPath("$[3].openTime").value("16:00"));

        // Monday and Saturday are gone: the list replaced the saved week
        assertThat(hours.findByStoreIdOrderByDayOfWeekAscOpenTimeAsc(storeId))
                .extracting(StoreOpeningHours::getDayOfWeek)
                .containsExactly(2, 3, 3, 3);
    }

    @Test
    void emptyListClosesTheStoreAllWeek() throws Exception {
        replace(owner, "[]").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get(URL, storeId)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void invalidListIsRejectedAndTheSavedWeekIsKept() throws Exception {
        replace(owner, """
                [{"dayOfWeek":2,"openTime":"09:00","closeTime":"12:00"},
                 {"dayOfWeek":2,"openTime":"11:00","closeTime":"13:00"},
                 {"dayOfWeek":8,"openTime":"9h","closeTime":"08:00"}]
                """)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(CODE).value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("[1].openTime"))
                .andExpect(jsonPath("$.errors[0].message").value("overlaps range [0] of the same day"))
                .andExpect(jsonPath("$.errors[1].field").value("[2].dayOfWeek"))
                .andExpect(jsonPath("$.errors[2].field").value("[2].openTime"));

        assertSavedWeekIsKept();
    }

    @Test
    void closingBeforeOpeningIsRejected() throws Exception {
        replace(owner, """
                [{"dayOfWeek":4,"openTime":"18:00","closeTime":"09:00"}]
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("[0].closeTime"))
                .andExpect(jsonPath("$.errors[0].message").value("must be after openTime"));

        assertSavedWeekIsKept();
    }

    @Test
    void fifthRangeOfADayIsRejected() throws Exception {
        replace(owner, """
                [{"dayOfWeek":5,"openTime":"08:00","closeTime":"09:00"},
                 {"dayOfWeek":5,"openTime":"10:00","closeTime":"11:00"},
                 {"dayOfWeek":5,"openTime":"12:00","closeTime":"13:00"},
                 {"dayOfWeek":5,"openTime":"14:00","closeTime":"15:00"},
                 {"dayOfWeek":5,"openTime":"16:00","closeTime":"17:00"}]
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("[4].dayOfWeek"))
                .andExpect(jsonPath("$.errors[0].message").value("at most 4 ranges per day"));

        assertSavedWeekIsKept();
    }

    @Test
    void unreadableBodyIsInvalidBody() throws Exception {
        for (String body : List.of("{\"dayOfWeek\":1}", "[{\"dayOfWeek\":\"monday\"}]", "[", "")) {
            replace(owner, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath(CODE).value("INVALID_BODY"));
        }
        assertSavedWeekIsKept();
    }

    @Test
    void anotherMerchantIsForbiddenAndTheSavedWeekIsKept() throws Exception {
        replace(newOwner(), "[]").andExpect(status().isForbidden());

        assertSavedWeekIsKept();
    }

    @Test
    void customerIsForbidden() throws Exception {
        mvc.perform(put(URL, storeId).header(AUTHORIZATION, bearer(owner, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isForbidden());

        assertSavedWeekIsKept();
    }

    @Test
    void missingTokenIsUnauthorized() throws Exception {
        mvc.perform(put(URL, storeId).contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isUnauthorized());

        assertSavedWeekIsKept();
    }

    @Test
    void unknownStoreIsNotFoundOnReplace() throws Exception {
        mvc.perform(put(URL, UUID.randomUUID()).header(AUTHORIZATION, bearer(owner, MERCHANT))
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath(CODE).value("STORE_NOT_FOUND"));
    }

    @Test
    void twoReplacementsAtTheSameTimeAreNeverMixed() throws Exception {
        String mornings = """
                [{"dayOfWeek":1,"openTime":"08:00","closeTime":"12:00"},
                 {"dayOfWeek":2,"openTime":"08:00","closeTime":"12:00"}]
                """;
        String afternoons = """
                [{"dayOfWeek":1,"openTime":"14:00","closeTime":"18:00"},
                 {"dayOfWeek":2,"openTime":"14:00","closeTime":"18:00"},
                 {"dayOfWeek":3,"openTime":"14:00","closeTime":"18:00"}]
                """;
        for (int round = 0; round < 5; round++) {
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                List<Future<Integer>> results = new ArrayList<>();
                for (String week : List.of(mornings, afternoons)) {
                    results.add(pool.submit(() -> {
                        start.await();
                        return replace(owner, week).andReturn().getResponse().getStatus();
                    }));
                }
                start.countDown();
                for (Future<Integer> result : results) {
                    assertThat(result.get(30, SECONDS)).isEqualTo(200);
                }
            } finally {
                pool.shutdownNow();
            }
            List<LocalTime> openings = hours.findByStoreIdOrderByDayOfWeekAscOpenTimeAsc(storeId).stream()
                    .map(StoreOpeningHours::getOpenTime).toList();
            // Exactly one of the two weeks, never a mix or both
            assertThat(openings).isIn(
                    List.of(LocalTime.of(8, 0), LocalTime.of(8, 0)),
                    List.of(LocalTime.of(14, 0), LocalTime.of(14, 0), LocalTime.of(14, 0)));
        }
    }

    private void assertSavedWeekIsKept() {
        assertThat(hours.findByStoreIdOrderByDayOfWeekAscOpenTimeAsc(storeId))
                .extracting(StoreOpeningHours::getDayOfWeek, StoreOpeningHours::getOpenTime)
                .containsExactly(
                        tuple(1, LocalTime.of(9, 0)),
                        tuple(1, LocalTime.of(14, 0)),
                        tuple(6, LocalTime.of(9, 0)));
    }

    private ResultActions replace(UUID user, String body) throws Exception {
        return mvc.perform(put(URL, storeId).header(AUTHORIZATION, bearer(user, MERCHANT))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private UUID newOwner() {
        UUID id = UUID.randomUUID();
        owners.add(id);
        return id;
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
