package com.shoploc.store.product;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import com.shoploc.store.store.Article;
import com.shoploc.store.store.ArticleRepository;
import com.shoploc.store.store.Store;
import com.shoploc.store.store.StoreRepository;
import com.shoploc.store.store.StoreStatus;

class DataInitializerTest {

    private final ArticleRepository articleRepository = mock(ArticleRepository.class);
    private final StoreRepository storeRepository = mock(StoreRepository.class);
    private final DataInitializer initializer = new DataInitializer(articleRepository, storeRepository);

    @Test
    void skipsInitializationWhenArticlesAlreadyExist() throws Exception {
        when(articleRepository.count()).thenReturn(1L);

        initializer.run();

        verify(storeRepository, never()).findById(any());
        verify(storeRepository, never()).save(any());
        verify(articleRepository, never()).save(any());
    }

    @Test
    void createsStoreWhenEmpty() throws Exception {
        UUID demoStoreId = UUID.fromString("00000000-0000-0000-0000-000000000011");

        when(articleRepository.count()).thenReturn(0L);
        when(storeRepository.findById(demoStoreId)).thenReturn(Optional.empty());

        initializer.run();

        verify(storeRepository).save(any(Store.class));
    }

    @Test
    void createsTwoArticlesWhenEmpty() throws Exception {
        UUID demoStoreId = UUID.fromString("00000000-0000-0000-0000-000000000011");

        when(articleRepository.count()).thenReturn(0L);
        when(storeRepository.findById(demoStoreId)).thenReturn(Optional.empty());

        initializer.run();

        verify(articleRepository, times(2)).save(any(Article.class));
    }

    @Test
    void skipsStoreCreationIfStoreExists() throws Exception {
        UUID demoStoreId = UUID.fromString("00000000-0000-0000-0000-000000000011");
        UUID demoOwnerId = UUID.fromString("00000000-0000-0000-0000-000000000001");

        Store existingStore = new Store(demoOwnerId, "Boulangerie du Coin", "123 Main Street", StoreStatus.ACTIVE, 30);

        when(articleRepository.count()).thenReturn(0L);
        when(storeRepository.findById(demoStoreId)).thenReturn(Optional.of(existingStore));

        initializer.run();

        verify(storeRepository, never()).save(any());
        verify(articleRepository, times(2)).save(any(Article.class));
    }
}
