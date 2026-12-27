package com.shoploc.store.service;

import com.shoploc.store.dto.OpeningHoursRange;
import com.shoploc.store.entity.StoreOpeningHours;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import com.shoploc.store.exception.InvalidOpeningHoursException;
import com.shoploc.store.exception.InvalidOpeningHoursException.FieldProblem;
import org.junit.jupiter.api.Test;

class OpeningHoursRulesTest {

    private static final UUID STORE = UUID.randomUUID();

    private static OpeningHoursRange range(Integer day, String open, String close) {
        return new OpeningHoursRange(day, open, close);
    }

    private static List<FieldProblem> problems(List<OpeningHoursRange> ranges) {
        try {
            OpeningHoursRules.validate(STORE, ranges);
        } catch (InvalidOpeningHoursException e) {
            return e.getProblems();
        }
        throw new AssertionError("The list should be rejected");
    }

    @Test
    void validWeekIsSortedByDayThenOpeningTime() {
        List<StoreOpeningHours> rows = OpeningHoursRules.validate(STORE, List.of(
                range(2, "14:00", "19:00"),
                range(1, "09:00", "12:00"),
                range(2, "09:00", "12:00")));

        assertThat(rows).extracting(StoreOpeningHours::getDayOfWeek, StoreOpeningHours::getOpenTime)
                .containsExactly(
                        tuple(1, LocalTime.of(9, 0)),
                        tuple(2, LocalTime.of(9, 0)),
                        tuple(2, LocalTime.of(14, 0)));
        assertThat(rows).allSatisfy(row -> assertThat(row.getStoreId()).isEqualTo(STORE));
    }

    @Test
    void emptyListClosesTheStoreAllWeek() {
        assertThat(OpeningHoursRules.validate(STORE, List.of())).isEmpty();
    }

    @Test
    void rangeMayStartWhenThePreviousOneEnds() {
        assertThat(OpeningHoursRules.validate(STORE, List.of(
                range(3, "12:00", "14:00"), range(3, "09:00", "12:00")))).hasSize(2);
    }

    @Test
    void sameHoursOnTwoDaysDoNotOverlap() {
        assertThat(OpeningHoursRules.validate(STORE, List.of(
                range(1, "09:00", "18:00"), range(2, "09:00", "18:00")))).hasSize(2);
    }

    @Test
    void overlappingRangesOfTheSameDayAreRejected() {
        assertThat(problems(List.of(range(1, "09:00", "13:00"), range(1, "12:00", "18:00"))))
                .containsExactly(new FieldProblem("[1].openTime", "overlaps range [0] of the same day"));
    }

    @Test
    void rangeInsideAnotherIsRejected() {
        assertThat(problems(List.of(range(1, "10:00", "11:00"), range(1, "09:00", "18:00"))))
                .extracting(FieldProblem::field).containsExactly("[0].openTime");
    }

    @Test
    void rangeAfterAShortOneButInsideALongOneIsRejected() {
        assertThat(problems(List.of(range(1, "09:00", "18:00"), range(1, "10:00", "11:00"), range(1, "12:00", "13:00"))))
                .extracting(FieldProblem::field).containsExactly("[1].openTime", "[2].openTime");
    }

    @Test
    void closingTimeMustBeAfterOpeningTime() {
        assertThat(problems(List.of(range(1, "18:00", "09:00"), range(2, "09:00", "09:00"))))
                .containsExactly(
                        new FieldProblem("[0].closeTime", "must be after openTime"),
                        new FieldProblem("[1].closeTime", "must be after openTime"));
    }

    @Test
    void dayMustBeBetweenMondayAndSunday() {
        assertThat(problems(List.of(range(0, "09:00", "12:00"), range(8, "09:00", "12:00"), range(null, "09:00", "12:00"))))
                .extracting(FieldProblem::field)
                .containsExactly("[0].dayOfWeek", "[1].dayOfWeek", "[2].dayOfWeek");
    }

    @Test
    void timesMustUseTheFormatHourMinute() {
        assertThat(problems(List.of(
                range(1, "9:00", "12:00"),
                range(1, "09:00:00", "12:00"),
                range(1, "24:00", "12:00"),
                range(1, "09:00", null),
                range(1, "", "12:60"))))
                .extracting(FieldProblem::field)
                .containsExactly("[0].openTime", "[1].openTime", "[2].openTime", "[3].closeTime",
                        "[4].openTime", "[4].closeTime");
    }

    @Test
    void nullRangeIsRejected() {
        assertThat(problems(Arrays.asList(range(1, "09:00", "12:00"), null)))
                .containsExactly(new FieldProblem("[1]", "must not be null"));
    }

    @Test
    void atMostFourRangesPerDay() {
        List<OpeningHoursRange> ranges = List.of(
                range(5, "08:00", "09:00"), range(5, "10:00", "11:00"), range(5, "12:00", "13:00"),
                range(5, "14:00", "15:00"), range(5, "16:00", "17:00"));

        assertThat(problems(ranges)).containsExactly(new FieldProblem("[4].dayOfWeek", "at most 4 ranges per day"));
    }

    @Test
    void fourRangesOnEveryDayAreAccepted() {
        List<OpeningHoursRange> ranges = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            for (int hour = 8; hour < 16; hour += 2) {
                ranges.add(range(day, String.format("%02d:00", hour), String.format("%02d:00", hour + 1)));
            }
        }
        assertThat(OpeningHoursRules.validate(STORE, ranges)).hasSize(OpeningHoursRules.MAX_RANGES);
    }

    @Test
    void moreThanTwentyEightRangesAreRejectedAtOnce() {
        List<OpeningHoursRange> ranges = new ArrayList<>();
        for (int i = 0; i <= OpeningHoursRules.MAX_RANGES; i++) {
            ranges.add(range(1, "09:00", "10:00"));
        }
        assertThatThrownBy(() -> OpeningHoursRules.validate(STORE, ranges))
                .isInstanceOfSatisfying(InvalidOpeningHoursException.class, e -> assertThat(e.getProblems())
                        .containsExactly(new FieldProblem("[28]", "at most 28 ranges per week (4 per day)")));
    }
}
