package com.shoploc.store.store;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Body of POST /api/stores. The owner and the status never come from the body. */
@Schema(description = "Profile of the new store")
public record CreateStoreRequest(
        @Schema(example = "Boulangerie du Vieux-Lille", requiredMode = RequiredMode.REQUIRED)
        @NotBlank @Size(max = 150)
        String name,

        @Schema(example = "Sourdough bread and home-made pastries", nullable = true)
        @Size(max = 2000)
        String description,

        @Schema(example = "12 rue de la Monnaie, 59000 Lille", requiredMode = RequiredMode.REQUIRED)
        @NotBlank @Size(max = 255)
        String address,

        @Schema(description = "Optional, given together with longitude; rounded to 6 decimals",
                example = "50.640224", nullable = true)
        @DecimalMin("-90") @DecimalMax("90")
        BigDecimal latitude,

        @Schema(description = "Optional, given together with latitude; rounded to 6 decimals",
                example = "3.062451", nullable = true)
        @DecimalMin("-180") @DecimalMax("180")
        BigDecimal longitude,

        @Schema(description = "Minutes a ready order stays available for pick-up",
                example = "60", defaultValue = "60", minimum = "1")
        @Positive
        Integer pickupExpiryDelayMin) {

    /** A store has both coordinates or none: without them it is still visible but left out of itineraries. */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "latitude and longitude must be given together")
    public boolean isCoordinatesComplete() {
        return (latitude == null) == (longitude == null);
    }
}
