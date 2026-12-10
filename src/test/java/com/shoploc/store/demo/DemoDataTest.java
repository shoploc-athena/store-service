package com.shoploc.store.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import com.shoploc.store.StoreServiceApplication;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.product.CatalogArticle;
import com.shoploc.store.product.CatalogService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The "demo" profile loads the fictitious stores and articles of the instance's city (GLOP-109).
 * Each test starts the real application on its own database, like one city instance of the docker-compose.
 */
class DemoDataTest {

    private static final String LILLE_MERCHANT_1 = "00000000-0000-4000-8000-110000000011";
    private static final String LILLE_MERCHANT_2 = "00000000-0000-4000-8000-110000000012";
    private static final String LILLE_MERCHANT_3 = "00000000-0000-4000-8000-110000000013";
    private static final String PARIS_MERCHANT = "00000000-0000-4000-8000-210000000011";
    private static final String COUNT_STORES = "SELECT count(*) FROM store";
    private static final String COUNT_ARTICLES = "SELECT count(*) FROM article";
    private static final String COUNT_HOURS = "SELECT count(*) FROM store_opening_hours";

    @Test
    void lilleGetsThreeStoresOfFiveArticlesAndRestartingCreatesNoDuplicate() throws IOException {
        String url = createDatabase("store_demo_lille");

        try (ConfigurableApplicationContext app = start(url, "lille", "demo")) {
            JdbcTemplate jdbc = app.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForList("SELECT owner_id::text FROM store WHERE status = 'ACTIVE'"
                    + " AND latitude IS NOT NULL AND longitude IS NOT NULL", String.class))
                    .containsExactlyInAnyOrder(LILLE_MERCHANT_1, LILLE_MERCHANT_2, LILLE_MERCHANT_3);
            assertThat(jdbc.queryForList("SELECT count(*) FROM article WHERE published AND type = 'PRODUCT'"
                    + " GROUP BY store_id", Long.class)).containsExactly(5L, 5L, 5L);
            assertThat(count(jdbc, "SELECT count(DISTINCT store_id) FROM store_opening_hours")).isEqualTo(3);
            assertThat(jdbc.queryForList("SELECT a.name FROM stock s JOIN article a ON a.id = s.article_id"
                    + " WHERE s.available_quantity = 0", String.class)).containsExactly("Pain aux figues");

            // The public catalogue shows the 15 articles, the out-of-stock one included
            List<CatalogArticle> catalogue = app.getBean(CatalogService.class).list(null, 0, 100).getContent();
            assertThat(catalogue).hasSize(15);
            assertThat(catalogue).filteredOn(article -> !article.inStock()).extracting(CatalogArticle::name)
                    .containsExactly("Pain aux figues");

            // Flyway replays a repeatable migration when the file changes: no duplicate either
            long hours = count(jdbc, COUNT_HOURS);
            replay(jdbc, "db/demo/lille/R__demo_lille.sql", "lille");
            assertThat(count(jdbc, COUNT_STORES)).isEqualTo(3);
            assertThat(count(jdbc, COUNT_ARTICLES)).isEqualTo(15);
            assertThat(count(jdbc, COUNT_HOURS)).isEqualTo(hours);
        }

        try (ConfigurableApplicationContext restarted = start(url, "lille", "demo")) {
            JdbcTemplate jdbc = restarted.getBean(JdbcTemplate.class);
            assertThat(count(jdbc, COUNT_STORES)).isEqualTo(3);
            assertThat(count(jdbc, COUNT_ARTICLES)).isEqualTo(15);
        }
    }

    @Test
    void parisGetsOnlyItsOwnStoreAndTwoArticles() {
        String url = createDatabase("store_demo_paris");

        try (ConfigurableApplicationContext app = start(url, "paris", "demo")) {
            JdbcTemplate jdbc = app.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForList("SELECT owner_id::text FROM store", String.class))
                    .containsExactly(PARIS_MERCHANT);
            assertThat(count(jdbc, COUNT_ARTICLES)).isEqualTo(2);
            assertThat(count(jdbc, "SELECT count(*) FROM store WHERE name = 'Le Fournil des Flandres'")).isZero();
        }
    }

    @Test
    void demoDataOfACityIsNeverLoadedInAnotherOne() {
        String url = createDatabase("store_demo_no_city");

        // No city: the location would cover every city, the guard of each file stops the migration
        assertThatThrownBy(() -> start(url, "", "demo")).hasStackTraceContaining("demo data cannot be loaded");
    }

    @Test
    void withoutTheDemoProfileNothingIsLoaded() {
        String url = createDatabase("store_demo_off");

        try (ConfigurableApplicationContext app = start(url, "lille", "default")) {
            assertThat(count(app.getBean(JdbcTemplate.class), COUNT_STORES)).isZero();
        }
    }

    private static long count(JdbcTemplate jdbc, String sql) {
        Long count = jdbc.queryForObject(sql, Long.class);
        return count == null ? 0 : count;
    }

    /** Runs the demo file again, with the placeholder replaced like Flyway does. */
    private static void replay(JdbcTemplate jdbc, String path, String city) throws IOException {
        String sql = new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8).replace("${city}", city);
        jdbc.execute(sql);
    }

    private static String createDatabase(String name) {
        PostgreSQLContainer postgres = TestcontainersConfiguration.postgres();
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot create database " + name, e);
        }
        return "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/" + name;
    }

    private static ConfigurableApplicationContext start(String url, String city, String profile) {
        PostgreSQLContainer postgres = TestcontainersConfiguration.postgres();
        return new SpringApplicationBuilder(StoreServiceApplication.class)
                .web(WebApplicationType.NONE)
                .run(
                        "--spring.profiles.active=" + profile,
                        "--shoploc.city=" + city,
                        "--spring.datasource.url=" + url,
                        "--spring.datasource.username=" + postgres.getUsername(),
                        "--spring.datasource.password=" + postgres.getPassword());
    }
}
