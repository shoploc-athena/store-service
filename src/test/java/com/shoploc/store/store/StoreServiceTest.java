package com.shoploc.store.store;

import com.shoploc.store.dto.CreateStoreRequest;
import com.shoploc.store.entity.Store;
import com.shoploc.store.entity.StoreStatus;
import com.shoploc.store.repository.StoreRepository;
import com.shoploc.store.service.StoreService;
import com.shoploc.store.service.StoreOwnershipChecker;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import com.shoploc.store.exception.StoreAlreadyExistsException;

class StoreServiceTest {

    private final StoreRepository repository = mock(StoreRepository.class);
    private final StoreService service =
            new StoreService(repository, mock(StoreOwnershipChecker.class), Clock.systemUTC());

    @Test
    void createStoreChecksOwnerIdUniqueness() {
        UUID ownerId = UUID.randomUUID();
        when(repository.existsByOwnerId(ownerId)).thenReturn(false);

        Store savedStore = mock(Store.class);
        when(savedStore.getId()).thenReturn(UUID.randomUUID());
        when(savedStore.getOwnerId()).thenReturn(ownerId);
        when(savedStore.getName()).thenReturn("My Shop");
        when(savedStore.getDescription()).thenReturn("Fresh bread");
        when(savedStore.getAddress()).thenReturn("123 Rue de Lille");
        when(savedStore.getLatitude()).thenReturn(null);
        when(savedStore.getLongitude()).thenReturn(null);
        when(savedStore.getPickupExpiryDelayMin()).thenReturn(60);
        when(savedStore.getStatus()).thenReturn(StoreStatus.ACTIVE);
        when(savedStore.getVersion()).thenReturn(0);
        when(repository.saveAndFlush(any(Store.class))).thenReturn(savedStore);

        service.create(ownerId, new CreateStoreRequest("My Shop", "Fresh bread", "123 Rue de Lille", null, null, null));

        verify(repository).existsByOwnerId(ownerId);
        verify(repository).saveAndFlush(any(Store.class));
    }

    @Test
    void createStoreWhenAlreadyExistingThrows() {
        UUID ownerId = UUID.randomUUID();
        when(repository.existsByOwnerId(ownerId)).thenReturn(true);

        var request = new CreateStoreRequest("Shop", "Desc", "Addr", null, null, null);
        assertThatThrownBy(() -> service.create(ownerId, request))
                .isInstanceOf(StoreAlreadyExistsException.class);
    }

    @Test
    void createStoreWithRaceConditionThrows() {
        UUID ownerId = UUID.randomUUID();
        when(repository.existsByOwnerId(ownerId)).thenReturn(false);

        ConstraintViolationException constraintViolation = mock(ConstraintViolationException.class);
        when(constraintViolation.getConstraintName()).thenReturn("store_owner_unique");

        DataIntegrityViolationException dataException = new DataIntegrityViolationException("Duplicate", constraintViolation);
        when(repository.saveAndFlush(any(Store.class))).thenThrow(dataException);

        var request = new CreateStoreRequest("Shop", "Desc", "Addr", null, null, null);
        assertThatThrownBy(() -> service.create(ownerId, request))
                .isInstanceOf(StoreAlreadyExistsException.class);
    }

    @Test
    void createStoreWithCustomPickupDelay() {
        UUID ownerId = UUID.randomUUID();
        when(repository.existsByOwnerId(ownerId)).thenReturn(false);

        Store savedStore = mock(Store.class);
        when(savedStore.getId()).thenReturn(UUID.randomUUID());
        when(savedStore.getOwnerId()).thenReturn(ownerId);
        when(savedStore.getName()).thenReturn("My Shop");
        when(savedStore.getDescription()).thenReturn("Fresh bread");
        when(savedStore.getAddress()).thenReturn("123 Rue de Lille");
        when(savedStore.getLatitude()).thenReturn(null);
        when(savedStore.getLongitude()).thenReturn(null);
        when(savedStore.getPickupExpiryDelayMin()).thenReturn(120);
        when(savedStore.getStatus()).thenReturn(StoreStatus.ACTIVE);
        when(savedStore.getVersion()).thenReturn(0);
        when(repository.saveAndFlush(any(Store.class))).thenReturn(savedStore);

        service.create(ownerId, new CreateStoreRequest("My Shop", "Fresh bread", "123 Rue de Lille", null, null, 120));

        verify(repository).saveAndFlush(any(Store.class));
    }
}
