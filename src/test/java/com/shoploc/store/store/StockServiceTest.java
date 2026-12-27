package com.shoploc.store.store;

import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.ReservationStatus;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.service.StockService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import com.shoploc.store.TestcontainersConfiguration;
import com.shoploc.store.exception.ArticleNotFoundException;
import com.shoploc.store.exception.StockException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class StockServiceTest {

    @Autowired StockService service;
    @Autowired StoreRepository stores;
    @Autowired ArticleRepository articles;
    @Autowired StockRepository stocks;

    private UUID owner;
    private UUID storeId;
    private UUID articleId;

    @BeforeEach
    void setUp() {
        owner = UUID.randomUUID();
        storeId = stores.saveAndFlush(new Store(owner, "Stock store", "Address", StoreStatus.ACTIVE, 30)).getId();
        articleId = product(storeId, 10);
    }

    @Test
    void getReturnsQuantitiesAndOutOfStockFlag() {
        var stock = service.get(storeId, articleId);
        assertThat(stock.availableQuantity()).isEqualTo(10);
        assertThat(stock.reservedQuantity()).isZero();
        assertThat(stock.outOfStock()).isFalse();
    }

    @Test
    void ownerSetsQuantityAndZeroMeansOutOfStock() {
        var stock = service.update(storeId, articleId, jwt(owner), 0, 0);
        assertThat(stock.availableQuantity()).isZero();
        assertThat(stock.outOfStock()).isTrue();
        assertThat(stock.version()).isEqualTo(1);
    }

    @Test
    void updateRejectsNegativeQuantity() {
        Jwt ownerJwt = jwt(owner);
        assertThatThrownBy(() -> service.update(storeId, articleId, ownerJwt, -1, 0))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
    }

    @Test
    void updateRejectsStaleVersion() {
        Jwt ownerJwt = jwt(owner);
        assertThatThrownBy(() -> service.update(storeId, articleId, ownerJwt, 5, 7))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getCode()).isEqualTo("STALE_STOCK_VERSION"));
    }

    @Test
    void updateRejectsAnotherMerchant() {
        Jwt otherMerchant = jwt(UUID.randomUUID());
        assertThatThrownBy(() -> service.update(storeId, articleId, otherMerchant, 5, 0))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void articleOfAnotherStoreIsNotFound() {
        UUID otherStore = stores.saveAndFlush(new Store(UUID.randomUUID(), "Other", "Address", StoreStatus.ACTIVE, 30)).getId();
        UUID otherArticle = product(otherStore, 3);
        Jwt ownerJwt = jwt(owner);
        assertThatThrownBy(() -> service.update(storeId, otherArticle, ownerJwt, 99, 0))
                .isInstanceOf(ArticleNotFoundException.class);
    }

    @Test
    void serviceArticleHasNoStock() {
        UUID serviceId = articles.saveAndFlush(new Article(storeId, "Repair", 500L, ArticleType.SERVICE)).getId();
        assertThatThrownBy(() -> service.get(storeId, serviceId))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_A_PRODUCT"));
    }

    @Test
    void productWithoutStockRowIsAnError() {
        UUID broken = articles.saveAndFlush(new Article(storeId, "No stock", 100L, ArticleType.PRODUCT)).getId();
        assertThatThrownBy(() -> service.get(storeId, broken)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reserveMovesQuantityFromAvailableToReserved() {
        var reservation = service.reserve(storeId, articleId, UUID.randomUUID(), 4);
        assertThat(reservation.status()).isEqualTo(ReservationStatus.RESERVED);
        assertQuantities(6, 4);
    }

    @Test
    void reserveTwiceForSameOrderIsIdempotent() {
        UUID order = UUID.randomUUID();
        var first = service.reserve(storeId, articleId, order, 4);
        var second = service.reserve(storeId, articleId, order, 4);
        assertThat(second.id()).isEqualTo(first.id());
        assertQuantities(6, 4);
    }

    @Test
    void reserveAgainWithOtherQuantityIsRejected() {
        UUID order = UUID.randomUUID();
        service.reserve(storeId, articleId, order, 4);
        assertThatThrownBy(() -> service.reserve(storeId, articleId, order, 5))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getCode()).isEqualTo("RESERVATION_MISMATCH"));
    }

    @Test
    void reserveMoreThanAvailableIsRejected() {
        UUID order = UUID.randomUUID();
        assertThatThrownBy(() -> service.reserve(storeId, articleId, order, 11))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getCode()).isEqualTo("INSUFFICIENT_STOCK"));
        assertQuantities(10, 0);
    }

    @Test
    void reserveZeroIsRejected() {
        UUID order = UUID.randomUUID();
        assertThatThrownBy(() -> service.reserve(storeId, articleId, order, 0))
                .isInstanceOfSatisfying(StockException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
    }

    @Test
    void consumeRemovesReservedWithoutTouchingAvailableAndIsIdempotent() {
        var reservation = service.reserve(storeId, articleId, UUID.randomUUID(), 4);
        service.consume(storeId, articleId, reservation.id());
        var again = service.consume(storeId, articleId, reservation.id());
        assertThat(again.status()).isEqualTo(ReservationStatus.CONSUMED);
        assertQuantities(6, 0);
    }

    @Test
    void releaseGivesQuantityBackAndIsIdempotent() {
        var reservation = service.reserve(storeId, articleId, UUID.randomUUID(), 4);
        service.release(storeId, articleId, reservation.id());
        var again = service.release(storeId, articleId, reservation.id());
        assertThat(again.status()).isEqualTo(ReservationStatus.RELEASED);
        assertQuantities(10, 0);
    }

    @Test
    void releasedReservationCannotBeConsumed() {
        var reservation = service.reserve(storeId, articleId, UUID.randomUUID(), 4);
        service.release(storeId, articleId, reservation.id());
        UUID reservationId = reservation.id();
        assertThatThrownBy(() -> service.consume(storeId, articleId, reservationId))
                .isInstanceOfSatisfying(StockException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_RESERVATION_STATE"));
    }

    @Test
    void unknownReservationIsNotFound() {
        UUID unknown = UUID.randomUUID();
        assertThatThrownBy(() -> service.release(storeId, articleId, unknown))
                .isInstanceOfSatisfying(StockException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RESERVATION_NOT_FOUND"));
    }

    @Test
    void reservationOfAnotherArticleIsNotFound() {
        UUID otherArticle = product(storeId, 5);
        var reservation = service.reserve(storeId, otherArticle, UUID.randomUUID(), 1);
        UUID reservationId = reservation.id();
        assertThatThrownBy(() -> service.consume(storeId, articleId, reservationId))
                .isInstanceOf(StockException.class);
    }

    private void assertQuantities(int available, int reserved) {
        var stock = service.get(storeId, articleId);
        assertThat(stock.availableQuantity()).isEqualTo(available);
        assertThat(stock.reservedQuantity()).isEqualTo(reserved);
    }

    private UUID product(UUID store, int quantity) {
        UUID id = articles.saveAndFlush(new Article(store, "Product " + UUID.randomUUID(), 100L, ArticleType.PRODUCT)).getId();
        Stock stock = new Stock(id);
        stock.setAvailableQuantity(quantity);
        stocks.saveAndFlush(stock);
        return id;
    }

    private static Jwt jwt(UUID user) {
        return Jwt.withTokenValue("test").header("alg", "HS256").subject(user.toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
    }
}
