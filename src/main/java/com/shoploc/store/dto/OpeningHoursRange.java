package com.shoploc.store.dto;

import java.time.format.DateTimeFormatter;
import io.swagger.v3.oas.annotations.media.Schema;
import com.shoploc.store.entity.StoreOpeningHours;

/**
 * One opening range of a day, in the local time of the store (no time zone).
 * Used in the request and in the response of the opening hours API.
 */
@Schema(description = "One opening range of a day, in the local time of the store")
public record OpeningHoursRange(
        @Schema(description = "1 (Monday) to 7 (Sunday)", example = "1") Integer dayOfWeek,
        @Schema(description = "Opening time, HH:mm", example = "09:00") String openTime,
        @Schema(description = "Closing time, HH:mm, after the opening time", example = "12:30") String closeTime) {

    static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    public static OpeningHoursRange from(StoreOpeningHours hours) {
        return new OpeningHoursRange(hours.getDayOfWeek(), hours.getOpenTime().format(HH_MM),
                hours.getCloseTime().format(HH_MM));
    }
}
