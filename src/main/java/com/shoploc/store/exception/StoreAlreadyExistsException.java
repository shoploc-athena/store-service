package com.shoploc.store.exception;

/** A merchant account can own only one store. */
public class StoreAlreadyExistsException extends RuntimeException {
    public StoreAlreadyExistsException() {
        super("This merchant already has a store");
    }
}
