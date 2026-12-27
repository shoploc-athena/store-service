package com.shoploc.store.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
import com.shoploc.store.entity.StoreExceptionalHours;

public interface StoreExceptionalHoursRepository extends JpaRepository<StoreExceptionalHours, UUID> {
}
