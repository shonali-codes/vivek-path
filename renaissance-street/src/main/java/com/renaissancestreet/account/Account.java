package com.renaissancestreet.account;

import java.io.Serializable;

/** The part of a user's row that a signed-in session needs. */
public record Account(long id, String displayName) implements Serializable {
}
