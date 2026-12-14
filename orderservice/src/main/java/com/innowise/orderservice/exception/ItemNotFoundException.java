package com.innowise.orderservice.exception;

import java.util.Collection;

public class ItemNotFoundException extends RuntimeException {

    public ItemNotFoundException(Long id) {
        super("Item with id " + id + " not found");
    }

    public ItemNotFoundException(Collection<Long> ids) {
        super("Items with ids " + ids + " not found");
    }
}
