package com.shoploc.store.exception;

import java.util.List;

/** The opening hours sent by the merchant break a rule: one entry per invalid field, nothing is saved. */
public class InvalidOpeningHoursException extends RuntimeException {

    /** {@code field} is the path in the request body, for example {@code [2].closeTime}. */
    public record FieldProblem(String field, String message) {
    }

    private final transient List<FieldProblem> problems;

    public InvalidOpeningHoursException(List<FieldProblem> problems) {
        super("Invalid opening hours");
        this.problems = List.copyOf(problems);
    }

    public List<FieldProblem> getProblems() {
        return problems;
    }
}
