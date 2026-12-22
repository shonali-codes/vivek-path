package com.renaissancestreet.account;

import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Turns a verified Google sign-in into a Renaissance Street account. */
@Service
public class StreetUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OidcUserService google = new OidcUserService();
    private final AccountRepository accounts;

    StreetUserService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) {
        OidcUser user = google.loadUser(request);
        if (!StringUtils.hasText(user.getEmail())) {
            throw new OAuth2AuthenticationException(new OAuth2Error("email_missing"),
                    "Google did not share an email address");
        }
        // Never fall back to the email here: display names may be seen by others.
        String name = StringUtils.hasText(user.getFullName()) ? user.getFullName().strip() : "Friend";
        return new StreetUser(user, accounts.signIn(user.getSubject(), user.getEmail(), name));
    }
}
