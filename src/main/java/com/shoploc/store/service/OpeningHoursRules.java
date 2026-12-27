package com.shoploc.store.service;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import com.shoploc.store.exception.InvalidOpeningHoursException;
import com.shoploc.store.exception.InvalidOpeningHoursException.FieldProblem;
import com.shoploc.store.dto.OpeningHoursRange;
import com.shoploc.store.entity.StoreOpeningHours;

/**
 * Rules of a weekly schedule. A day has from 0 to 4 ranges; a range closes after it opens and cannot
 * cross midnight; two ranges of the same day do not overlap (a range may start when the previous one ends).
 * An empty list is valid: the store is closed all week.
 */
final class OpeningHoursRules {

    static final int MAX_RANGES_PER_DAY = 4;
    static final int MAX_RANGES = 7 * MAX_RANGES_PER_DAY;

    private static final DateTimeFormatter STRICT_HH_MM =
            DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT);

    /** A range that passed the checks of its own fields, with its position in the request. */
    private record ParsedRange(int index, int dayOfWeek, LocalTime open, LocalTime close) {
    }

    private record IndexedProblem(int index, FieldProblem problem) {
    }

    private OpeningHoursRules() {
    }

    /**
     * Checks the whole week and returns the rows to save, sorted by day then opening time.
     *
     * @throws InvalidOpeningHoursException with every problem found, when one rule is broken
     */
    static List<StoreOpeningHours> validate(UUID storeId, List<OpeningHoursRange> ranges) {
        if (ranges.size() > MAX_RANGES) {
            throw new InvalidOpeningHoursException(List.of(new FieldProblem("[" + MAX_RANGES + "]",
                    "at most " + MAX_RANGES + " ranges per week (" + MAX_RANGES_PER_DAY + " per day)")));
        }
        List<IndexedProblem> problems = new ArrayList<>();
        Map<Integer, List<ParsedRange>> byDay = new TreeMap<>();
        for (int i = 0; i < ranges.size(); i++) {
            ParsedRange parsed = parse(i, ranges.get(i), problems);
            if (parsed != null) {
                byDay.computeIfAbsent(parsed.dayOfWeek(), day -> new ArrayList<>()).add(parsed);
            }
        }
        List<StoreOpeningHours> rows = new ArrayList<>();
        for (List<ParsedRange> day : byDay.values()) {
            day.sort(Comparator.comparing(ParsedRange::open).thenComparing(ParsedRange::index));
            checkDay(day, problems);
            day.forEach(range -> rows.add(new StoreOpeningHours(storeId, range.dayOfWeek(), range.open(), range.close())));
        }
        if (!problems.isEmpty()) {
            throw new InvalidOpeningHoursException(problems.stream()
                    .sorted(Comparator.comparingInt(IndexedProblem::index))
                    .map(IndexedProblem::problem)
                    .toList());
        }
        return rows;
    }

    /** Checks the fields of one range; returns null and records the problems when one is invalid. */
    private static ParsedRange parse(int index, OpeningHoursRange range, List<IndexedProblem> problems) {
        String prefix = "[" + index + "]";
        if (range == null) {
            problems.add(new IndexedProblem(index, new FieldProblem(prefix, "must not be null")));
            return null;
        }
        boolean valid = true;
        Integer day = range.dayOfWeek();
        if (day == null || day < 1 || day > 7) {
            problems.add(new IndexedProblem(index, new FieldProblem(prefix + ".dayOfWeek",
                    "must be between 1 (Monday) and 7 (Sunday)")));
            valid = false;
        }
        LocalTime open = parseTime(range.openTime());
        if (open == null) {
            problems.add(new IndexedProblem(index, new FieldProblem(prefix + ".openTime", "must be a time in the format HH:mm")));
            valid = false;
        }
        LocalTime close = parseTime(range.closeTime());
        if (close == null) {
            problems.add(new IndexedProblem(index, new FieldProblem(prefix + ".closeTime", "must be a time in the format HH:mm")));
            valid = false;
        }
        if (open != null && close != null && !close.isAfter(open)) {
            problems.add(new IndexedProblem(index, new FieldProblem(prefix + ".closeTime", "must be after openTime")));
            valid = false;
        }
        return valid ? new ParsedRange(index, day, open, close) : null;
    }

    /** The ranges of one day, sorted by opening time: at most 4, and no overlap. */
    private static void checkDay(List<ParsedRange> day, List<IndexedProblem> problems) {
        for (int i = MAX_RANGES_PER_DAY; i < day.size(); i++) {
            ParsedRange extra = day.get(i);
            problems.add(new IndexedProblem(extra.index(), new FieldProblem("[" + extra.index() + "].dayOfWeek",
                    "at most " + MAX_RANGES_PER_DAY + " ranges per day")));
        }
        // Compared with the range that closes last so far, so a range inside a long one is always found
        ParsedRange latest = day.get(0);
        for (int i = 1; i < day.size(); i++) {
            ParsedRange current = day.get(i);
            if (current.open().isBefore(latest.close())) {
                problems.add(new IndexedProblem(current.index(), new FieldProblem("[" + current.index() + "].openTime",
                        "overlaps range [" + latest.index() + "] of the same day")));
            }
            if (current.close().isAfter(latest.close())) {
                latest = current;
            }
        }
    }

    private static LocalTime parseTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return LocalTime.parse(text, STRICT_HH_MM);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
