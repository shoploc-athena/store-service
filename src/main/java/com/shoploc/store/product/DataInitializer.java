package com.shoploc.store.product;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import com.shoploc.store.store.Article;
import com.shoploc.store.store.ArticleRepository;
import com.shoploc.store.store.ArticleType;
import com.shoploc.store.store.Store;
import com.shoploc.store.store.StoreRepository;
import com.shoploc.store.store.StoreStatus;
import java.util.UUID;

@Component
@Profile("dev")
public class DataInitializer implements CommandLineRunner {

    private final ArticleRepository articleRepository;
    private final StoreRepository storeRepository;

    public DataInitializer(ArticleRepository articleRepository, StoreRepository storeRepository) {
        this.articleRepository = articleRepository;
        this.storeRepository = storeRepository;
    }

    @Override
    public void run(String... args) {
        if (articleRepository.count() == 0) {
            UUID demoOwnerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID demoStoreId = UUID.fromString("00000000-0000-0000-0000-000000000011");

            if (storeRepository.findById(demoStoreId).isEmpty()) {
                Store demoStore = new Store(
                        demoOwnerId,
                        "Boulangerie du Coin",
                        "123 Main Street",
                        StoreStatus.ACTIVE,
                        30
                );
                storeRepository.save(demoStore);
            }

            Article baguette = new Article(demoStoreId, "Baguette", 110L, ArticleType.PRODUCT);
            baguette.setDescription("Traditional French baguette, baked every morning");
            baguette.setPublished(true);
            articleRepository.save(baguette);

            Article fromage = new Article(demoStoreId, "Fromage de chèvre", 650L, ArticleType.PRODUCT);
            fromage.setDescription("Fresh local goat cheese");
            fromage.setPublished(true);
            articleRepository.save(fromage);
        }
    }
}
