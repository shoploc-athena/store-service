package com.shoploc.store.store;

import java.math.BigDecimal;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Body of PUT /api/stores/{id}: the whole profile is replaced (a missing optional field is erased).
 * The owner and the status cannot be changed by this route.
 */
@Schema(description = "New profile of the store, with the version read before the change")
public record UpdateStoreRequest(
        @Schema(example = "Boulangerie du Vieux-Lille", requiredMode = RequiredMode.REQUIRED)
        @NotBlank @Size(max = 150)
        String name,

        @Schema(description = "null removes the description", nullable = true)
        @Size(max = 2000)
        String description,

        @Schema(example = "12 rue de la Monnaie, 59000 Lille", requiredMode = RequiredMode.REQUIRED)
        @NotBlank @Size(max = 255)
        String address,

        @Schema(description = "Given together with longitude; both null remove the position", nullable = true)
        @DecimalMin("-90") @DecimalMax("90")
        BigDecimal latitude,

        @Schema(description = "Given together with latitude; both null remove the position", nullable = true)
        @DecimalMin("-180") @DecimalMax("180")
        BigDecimal longitude,

        @Schema(example = "60", minimum = "1", requiredMode = RequiredMode.REQUIRED)
        @NotNull @Positive
        Integer pickupExpiryDelayMin,

        @Schema(description = "Version of the store read before the change (optimistic lock)",
                example = "0", requiredMode = RequiredMode.REQUIRED)
        @NotNull @PositiveOrZero
        Integer version) implements StoreProfile {
}
