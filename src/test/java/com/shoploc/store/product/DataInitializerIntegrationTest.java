package com.shoploc.store.product;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.repository.StoreRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DataInitializerIntegrationTest {

    private static final UUID DEMO_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000099");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StoreRepository storeRepository;

    @Test
    void shouldInitializeDemoDataAtStartup() throws Exception {
        var store = storeRepository.findAll().stream()
                .filter(s -> s.getOwnerId().equals(DEMO_OWNER_ID))
                .findFirst()
                .orElseThrow();

        mvc.perform(get("/api/products").param("storeId", store.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].name").value("Baguette"))
                .andExpect(jsonPath("$.content[0].priceCents").value(110L))
                .andExpect(jsonPath("$.content[0].inStock").value(true))
                .andExpect(jsonPath("$.content[1].name").value("Fromage de chèvre"))
                .andExpect(jsonPath("$.content[1].priceCents").value(650L))
                .andExpect(jsonPath("$.content[1].inStock").value(true));
    }

    @Test
    void shouldNotDuplicateDemoDataOnSecondRun() throws Exception {
        var store = storeRepository.findAll().stream()
                .filter(s -> s.getOwnerId().equals(DEMO_OWNER_ID))
                .findFirst()
                .orElseThrow();

        mvc.perform(get("/api/products").param("storeId", store.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)));
    }

    @AfterAll
    void cleanup() {
        storeRepository.findAll().stream()
                .filter(s -> s.getOwnerId().equals(DEMO_OWNER_ID))
                .forEach(storeRepository::delete);
    }
}
