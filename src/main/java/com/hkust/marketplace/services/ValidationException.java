package com.hkust.marketplace.services;

import java.util.List;

/** One or more invalid input values. getErrors() lists every problem so the UI can show them all. */
public class ValidationException extends ServiceException {
    private final List<String> errors;

    public ValidationException(List<String> errors) {
        super(String.join("\n", errors));
        this.errors = List.copyOf(errors);
    }

    public ValidationException(String error) {
        this(List.of(error));
    }

    public List<String> getErrors() { return errors; }
}
