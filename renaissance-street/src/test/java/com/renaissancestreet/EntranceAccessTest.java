package com.renaissancestreet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.renaissancestreet.account.Account;
import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.account.StreetUser;
import com.renaissancestreet.support.Database;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Who may go where, and what they see there. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EntranceAccessTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired AccountRepository accounts;

    Account account;

    @BeforeEach
    void someoneWithAnAccount() {
        Database.clear(jdbc);
        account = accounts.signIn("sub-1", "asha@example.com", "Asha <b>Rao</b>");
    }

    RequestPostProcessor signedIn() {
        var token = OidcIdToken.withTokenValue("token").subject("sub-1").build();
        return oidcLogin().oidcUser(new StreetUser(
                new DefaultOidcUser(AuthorityUtils.createAuthorityList("OIDC_USER"), token), account));
    }

    @Test
    void welcomeOffersGoogleSignInAndNoPassword() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/oauth2/authorization/google\"")))
                .andExpect(content().string(not(containsString("<input"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/home", "/street", "/studio", "/studio/anything", "/unknown"})
    void everythingElseNeedsSignIn(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isFound()).andExpect(redirectedUrl("/"));
    }

    @Test
    void visitorSeesTheStreetAndAWayToBecomeAnArtist() throws Exception {
        mvc.perform(get("/home").with(signedIn()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/street\"")))
                .andExpect(content().string(containsString("Enter the Street")))
                .andExpect(content().string(containsString("Artist Studio")))
                .andExpect(content().string(not(containsString("href=\"/studio\""))))
                .andExpect(content().string(containsString("action=\"/become-an-artist\"")));
    }

    @Test
    void artistSeesBothEntrancesOpen() throws Exception {
        accounts.becomeArtist(account.id());

        mvc.perform(get("/home").with(signedIn()))
                .andExpect(content().string(containsString("href=\"/street\"")))
                .andExpect(content().string(containsString("href=\"/studio\"")))
                .andExpect(content().string(not(containsString("/become-an-artist"))));
    }

    @Test
    void homeEscapesTheNameAndHidesTheEmail() throws Exception {
        mvc.perform(get("/home").with(signedIn()))
                .andExpect(content().string(containsString("Asha &lt;b&gt;Rao&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("asha@example.com"))));
    }

    @Test
    void welcomeSendsSignedInPeopleHome() throws Exception {
        mvc.perform(get("/").with(signedIn())).andExpect(redirectedUrl("/home"));
    }

    @Test
    void anyoneSignedInMayEnterTheStreet() throws Exception {
        mvc.perform(get("/street").with(signedIn())).andExpect(status().isOk());
    }

    @Test
    void studioIsClosedToNonArtists() throws Exception {
        accounts.becomeArtist(accounts.signIn("sub-2", "b@example.com", "B").id());

        mvc.perform(get("/studio").with(signedIn())).andExpect(redirectedUrl("/home"));
        mvc.perform(get("/studio/anything").with(signedIn())).andExpect(redirectedUrl("/home"));
    }

    @Test
    void becomingAnArtistOpensTheStudioWithinTheSameSession() throws Exception {
        mvc.perform(post("/become-an-artist").with(signedIn()).with(csrf())).andExpect(redirectedUrl("/home"));

        mvc.perform(get("/studio").with(signedIn())).andExpect(status().isOk());
    }

    @Test
    void healthIsPublicAndSaysNothingMoreThanUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/env")).andExpect(redirectedUrl("/"));
    }

    @Test
    void forgedPostsAreRefused() throws Exception {
        mvc.perform(post("/logout").with(signedIn())).andExpect(status().isForbidden());
        mvc.perform(post("/become-an-artist").with(signedIn())).andExpect(status().isForbidden());
        assertThat(accounts.isArtist(account.id())).isFalse();
        mvc.perform(post("/logout").with(signedIn()).with(csrf())).andExpect(redirectedUrl("/"));
    }

    @Test
    void pagesAllowNoThirdPartyContentOrFraming() throws Exception {
        mvc.perform(get("/"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }
}
