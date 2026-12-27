package com.shoploc.store.config;

import java.util.UUID;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.shoploc.store.entity.Article;
import com.shoploc.store.entity.ArticleType;
import com.shoploc.store.entity.Stock;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.ArticleRepository;
import com.shoploc.store.repository.StockRepository;
import com.shoploc.store.repository.StoreRepository;

@Component
@Profile("dev")
public class DataInitializer implements CommandLineRunner {

    private static final UUID DEMO_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000099");

    private final StoreRepository storeRepository;
    private final ArticleRepository articleRepository;
    private final StockRepository stockRepository;

    public DataInitializer(StoreRepository storeRepository, ArticleRepository articleRepository,
            StockRepository stockRepository) {
        this.storeRepository = storeRepository;
        this.articleRepository = articleRepository;
        this.stockRepository = stockRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (storeRepository.existsByOwnerId(DEMO_OWNER_ID)) {
            return;
        }
        Store demoStore = storeRepository.save(
                new Store(DEMO_OWNER_ID, "Boulangerie du Coin", "123 Main Street", StoreStatus.ACTIVE, 30));
        addProduct(demoStore.getId(), "Baguette", "Traditional French baguette, baked every morning", 110L, 50);
        addProduct(demoStore.getId(), "Fromage de chèvre", "Fresh local goat cheese", 650L, 30);
    }

    private void addProduct(UUID storeId, String name, String description, long priceCents, int quantity) {
        Article article = new Article(storeId, name, priceCents, ArticleType.PRODUCT);
        article.setDescription(description);
        article.setPublished(true);
        Stock stock = new Stock(articleRepository.save(article).getId());
        stock.setAvailableQuantity(quantity);
        stockRepository.save(stock);
    }
}
