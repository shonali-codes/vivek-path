package com.renaissancestreet.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Numbered pages, counted from 1. Every list in the app is shown this way. */
public record Pages(int number, int count, int size) {

    public static final int SIZE = 24;

    /** Page 1 always exists, even when empty; any other page without items is a 404. */
    public static Pages of(int requested, int items) {
        int count = Math.max(1, Math.ceilDiv(items, SIZE));
        if (requested < 1 || requested > count) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new Pages(requested, count, SIZE);
    }

    public int offset() {
        return (number - 1) * size;
    }
}
