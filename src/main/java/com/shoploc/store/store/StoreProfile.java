package com.shoploc.store.store;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;

/** Profile fields shared by the creation and the update of a store. */
public interface StoreProfile {

    String name();

    String description();

    String address();

    BigDecimal latitude();

    BigDecimal longitude();

    /** A store has both coordinates or none: without them it is still visible but left out of itineraries. */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "latitude and longitude must be given together")
    default boolean isCoordinatesComplete() {
        return (latitude() == null) == (longitude() == null);
    }
}
