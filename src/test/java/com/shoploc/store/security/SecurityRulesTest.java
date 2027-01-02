package com.shoploc.store.security;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.shoploc.store.config.SecurityConfig;
import com.shoploc.store.controller.ProductController;
import com.shoploc.store.service.CatalogService;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.service.StoreOwnershipChecker;

/**
 * Tests the security rules on the HTTP layer, without a database
 * (the repositories are fakes made with Mockito).
 */
@WebMvcTest(controllers = {ProductController.class, SecurityProbeController.class})
@Import({SecurityConfig.class, ProblemJsonHandlers.class, StoreOwnershipChecker.class})
class SecurityRulesTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogService catalogService;

    @MockitoBean
    private StoreRepository storeRepository;

    private final UUID user = UUID.randomUUID();

    private String bearer(String token) {
        return "Bearer " + token;
    }

    // ---- public routes ----

    @Test
    void productsArePublic() throws Exception {
        when(catalogService.list(null, 0, 20)).thenReturn(Page.empty());
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void storeProfileAndOpeningHoursArePublic() throws Exception {
        // No controller exists yet for these routes: 404 (not 401) proves that security lets them through.
        UUID storeId = UUID.randomUUID();
        mockMvc.perform(get("/api/stores/" + storeId)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/stores/" + storeId + "/opening-hours")).andExpect(status().isNotFound());
    }

    // ---- 401: no valid token ----

    @Test
    void noTokenGives401WithProblemJson() throws Exception {
        mockMvc.perform(get("/api/private-probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void expiredTokenGives401() throws Exception {
        String token = TestTokens.token("lille", TestTokens.SECRET, user, "MERCHANT",
                Instant.now().minus(1, ChronoUnit.HOURS));

        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void modifiedTokenGives401() throws Exception {
        String token = TestTokens.valid(user, "MERCHANT");
        int lastDot = token.lastIndexOf('.');
        char first = token.charAt(lastDot + 1);
        String modified = token.substring(0, lastDot + 1) + (first == 'A' ? 'B' : 'A') + token.substring(lastDot + 2);

        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(modified)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFromAnotherCityGives401() throws Exception {
        String token = TestTokens.token("paris", TestTokens.SECRET, user, "MERCHANT",
                Instant.now().plus(10, ChronoUnit.MINUTES));

        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    // ---- 200: valid token ----

    @Test
    void validTokenOpensAPrivateRoute() throws Exception {
        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(TestTokens.valid(user, "CUSTOMER"))))
                .andExpect(status().isOk());
    }

    // ---- internal routes (between services): internal key only ----

    private static final String INTERNAL_KEY = "test-internal-key-test-internal-key-test";

    @Test
    void internalRouteWithoutKeyGives401WithProblemJson() throws Exception {
        mockMvc.perform(get("/internal/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.detail").value("Missing or invalid internal key"));
    }

    @Test
    void internalRouteWithAWrongKeyGives401() throws Exception {
        mockMvc.perform(get("/internal/probe").header(InternalApiKeyFilter.HEADER, INTERNAL_KEY + "x"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/internal/probe").header(InternalApiKeyFilter.HEADER, ""))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void internalRouteRefusesAUserToken() throws Exception {
        mockMvc.perform(get("/internal/probe")
                        .header("Authorization", bearer(TestTokens.valid(user, "ORDER_SERVICE"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void internalRouteWithTheKeyGets200() throws Exception {
        mockMvc.perform(get("/internal/probe").header(InternalApiKeyFilter.HEADER, INTERNAL_KEY))
                .andExpect(status().isOk());
    }

    @Test
    void internalKeyDoesNotOpenTheUserRoutes() throws Exception {
        mockMvc.perform(get("/api/private-probe").header(InternalApiKeyFilter.HEADER, INTERNAL_KEY))
                .andExpect(status().isUnauthorized());
    }

    // ---- 403 PASSWORD_CHANGE_REQUIRED: restricted token (claim pwd_change_required) ----

    @Test
    void restrictedTokenOnAPrivateRouteGives403PasswordChangeRequired() throws Exception {
        String token = TestTokens.withPasswordChangeRequired("lille", user, "ASSOCIATION", true);

        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"))
                .andExpect(jsonPath("$.detail").value("The password must be changed before any other action"));
    }

    @Test
    void restrictedTokenOfAMerchantOnHisOwnStoreGives403PasswordChangeRequired() throws Exception {
        String token = TestTokens.withPasswordChangeRequired("lille", user, "MERCHANT", true);

        mockMvc.perform(get("/api/stores/" + UUID.randomUUID() + "/probe").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        // Refused before reaching the controller: the store is never read.
        verifyNoInteractions(storeRepository);
    }

    @Test
    void restrictedTokenOnAPublicRouteGives403PasswordChangeRequired() throws Exception {
        String token = TestTokens.withPasswordChangeRequired("lille", user, "ASSOCIATION", true);

        mockMvc.perform(get("/api/products").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
    }

    @Test
    void restrictedTokenFromAnotherCityStillGives401() throws Exception {
        // The city is checked first: a token of another city is invalid here, restricted or not.
        String token = TestTokens.withPasswordChangeRequired("paris", user, "ASSOCIATION", true);

        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void claimSetToFalseKeepsTheCurrentBehaviour() throws Exception {
        String token = TestTokens.withPasswordChangeRequired("lille", user, "CUSTOMER", false);

        mockMvc.perform(get("/api/private-probe").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    // ---- 403, 404, 200: merchant routes ----

    @Test
    void customerOnAMerchantRouteGives403() throws Exception {
        mockMvc.perform(get("/api/stores/" + UUID.randomUUID() + "/probe")
                        .header("Authorization", bearer(TestTokens.valid(user, "CUSTOMER"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void merchantOnAStoreOfSomeoneElseGives403() throws Exception {
        UUID storeId = UUID.randomUUID();
        Store store = new Store(UUID.randomUUID(), "Shop", "1 rue de Lille", StoreStatus.ACTIVE, 30);
        when(storeRepository.findById(storeId)).thenReturn(Optional.of(store));

        mockMvc.perform(get("/api/stores/" + storeId + "/probe")
                        .header("Authorization", bearer(TestTokens.valid(user, "MERCHANT"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void merchantOnAnUnknownStoreGives404() throws Exception {
        UUID storeId = UUID.randomUUID();
        when(storeRepository.findById(storeId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/stores/" + storeId + "/probe")
                        .header("Authorization", bearer(TestTokens.valid(user, "MERCHANT"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));
    }

    @Test
    void merchantOnHisOwnStoreGets200() throws Exception {
        UUID storeId = UUID.randomUUID();
        Store store = new Store(user, "Shop", "1 rue de Lille", StoreStatus.ACTIVE, 30);
        when(storeRepository.findById(storeId)).thenReturn(Optional.of(store));

        mockMvc.perform(get("/api/stores/" + storeId + "/probe")
                        .header("Authorization", bearer(TestTokens.valid(user, "MERCHANT"))))
                .andExpect(status().isOk());
    }
}
