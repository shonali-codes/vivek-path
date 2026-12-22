package com.renaissancestreet.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import com.renaissancestreet.account.Account;
import com.renaissancestreet.account.StreetUser;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class SignedIn {

    private SignedIn() {
    }

    public static RequestPostProcessor as(Account account) {
        var token = OidcIdToken.withTokenValue("token").subject("sub-" + account.id()).build();
        return oidcLogin().oidcUser(new StreetUser(
                new DefaultOidcUser(AuthorityUtils.createAuthorityList("OIDC_USER"), token), account));
    }
}
