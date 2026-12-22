package com.renaissancestreet.account;

import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** A signed-in Google identity, tied to its Renaissance Street account. */
public class StreetUser extends DefaultOidcUser {

    private final Account account;

    public StreetUser(OidcUser google, Account account) {
        super(google.getAuthorities(), google.getIdToken(), google.getUserInfo());
        this.account = account;
    }

    public Account account() {
        return account;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof StreetUser user && account.id() == user.account.id();
    }

    @Override
    public int hashCode() {
        return Long.hashCode(account.id());
    }
}
