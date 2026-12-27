package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.ReservationStatus;
import com.shoploc.store.entity.StockReservation;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockReservationRepository;
import com.shoploc.store.repository.StoreRepository;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import com.shoploc.store.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * With a real server (MockMvc does not forward errors to /error): an unexpected error on an internal route
 * keeps its 5xx status, so order-service can retry it, instead of becoming a misleading 401.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class InternalErrorStatusTest {

    private static final String KEY = "test-internal-key-test-internal-key-test";

    @LocalServerPort int port;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockReservationRepository reservations;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void unexpectedErrorKeepsItsServerErrorStatus() throws Exception {
        // A product without stock row: releasing its reservation fails with an unexpected error
        UUID storeId = stores.saveAndFlush(new Store(UUID.randomUUID(), "Broken data", "Address",
                StoreStatus.ACTIVE, 30)).getId();
        UUID articleId = articles.saveAndFlush(new Article(storeId, "No stock row", 100L, ArticleType.PRODUCT)).getId();
        UUID order = UUID.randomUUID();
        reservations.saveAndFlush(new StockReservation(order, articleId, 1, ReservationStatus.RESERVED));

        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/internal/stock-reservations/" + order + "/release"))
                .header("X-Internal-Api-Key", KEY).POST(HttpRequest.BodyPublishers.noBody()));

        assertThat(response.statusCode()).isEqualTo(500);
    }

    @Test
    void errorFromSpringKeepsItsStatus() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/internal/stock-reservations"))
                .header("X-Internal-Api-Key", KEY).header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("not json")));

        assertThat(response.statusCode()).isEqualTo(415);
    }

    @Test
    void clientCallingTheErrorPageDirectlyStillNeedsAToken() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/error")).GET());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
