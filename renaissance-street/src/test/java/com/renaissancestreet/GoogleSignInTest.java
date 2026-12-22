package com.renaissancestreet;

import static com.renaissancestreet.support.Database.count;
import static org.assertj.core.api.Assertions.assertThat;

import com.renaissancestreet.support.Database;
import com.renaissancestreet.support.FakeGoogle;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The whole sign-in journey over real HTTP, against a stand-in for Google. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        // This client talks plain HTTP; browsers get Secure cookies by default.
        properties = "server.servlet.session.cookie.secure=false")
@ActiveProfiles("test")
class GoogleSignInTest {

    static final FakeGoogle google = new FakeGoogle();

    @DynamicPropertySource
    static void useFakeGoogle(DynamicPropertyRegistry registry) {
        google.properties().forEach((name, value) -> registry.add(name, () -> value));
    }

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void reset() {
        Database.clear(jdbc);
        google.reset();
    }

    @Test
    void firstSignInCreatesAnAccountAndLandsOnTheTwoEntrances() throws Exception {
        var page = signIn(browser());

        assertThat(page.uri().getPath()).isEqualTo("/home");
        assertThat(page.uri().getQuery()).isNull();
        assertThat(page.body()).contains("Asha Rao", "Enter the Street", "Artist Studio");
        assertThat(jdbc.sql("SELECT google_sub || ' ' || email || ' ' || display_name FROM users")
                .query(String.class).single()).isEqualTo("google-asha asha@example.com Asha Rao");
    }

    @Test
    void signingInAgainReusesTheAccount() throws Exception {
        signIn(browser());
        signIn(browser());

        assertThat(count(jdbc, "users")).isEqualTo(1);
    }

    @Test
    void signingOutEndsTheSession() throws Exception {
        var browser = browser();
        var home = signIn(browser);
        var csrf = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(home.body());
        assertThat(csrf.find()).isTrue();

        browser.send(HttpRequest.newBuilder(uri("/logout"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "_csrf=" + URLEncoder.encode(csrf.group(1), StandardCharsets.UTF_8)))
                .build(), HttpResponse.BodyHandlers.ofString());

        assertThat(open(browser, "/home").uri().getPath()).isEqualTo("/");
    }

    @Test
    void cancellingAtGoogleReturnsToWelcomeWithoutAnAccount() throws Exception {
        google.cancelled = true;

        assertSignInFailed(signIn(browser()));
    }

    @Test
    void replayedIdTokenIsRefused() throws Exception {
        google.forgedNonce = "from-another-session";

        assertSignInFailed(signIn(browser()));
    }

    @Test
    void missingEmailIsRefused() throws Exception {
        google.email = null;

        assertSignInFailed(signIn(browser()));
    }

    @Test
    void missingNameNeverFallsBackToTheEmail() throws Exception {
        google.name = null;

        assertThat(signIn(browser()).body()).contains("Friend").doesNotContain("asha@example.com");
    }

    private void assertSignInFailed(HttpResponse<String> page) {
        assertThat(page.uri().getPath()).isEqualTo("/");
        assertThat(page.body()).contains("Sign-in didn’t finish");
        assertThat(count(jdbc, "users")).isZero();
    }

    private static HttpClient browser() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager())
                .followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    private HttpResponse<String> signIn(HttpClient browser) throws IOException, InterruptedException {
        return open(browser, "/oauth2/authorization/google");
    }

    private HttpResponse<String> open(HttpClient browser, String path) throws IOException, InterruptedException {
        return browser.send(HttpRequest.newBuilder(uri(path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
