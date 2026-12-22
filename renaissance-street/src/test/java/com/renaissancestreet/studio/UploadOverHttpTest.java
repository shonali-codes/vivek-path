package com.renaissancestreet.studio;

import static com.renaissancestreet.support.Database.count;
import static org.assertj.core.api.Assertions.assertThat;

import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.support.Database;
import com.renaissancestreet.support.FakeGoogle;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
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

/** Real multipart requests through a real server, which MockMvc does not exercise. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "server.servlet.session.cookie.secure=false", "VIDEO_MAX_SIZE=64KB"})
@ActiveProfiles("test")
class UploadOverHttpTest {

    static final FakeGoogle google = new FakeGoogle();

    @DynamicPropertySource
    static void useFakeGoogle(DynamicPropertyRegistry registry) {
        google.properties().forEach((name, value) -> registry.add(name, () -> value));
    }

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired AccountRepository accounts;
    @Autowired GalleryRepository galleries;

    final HttpClient browser = HttpClient.newBuilder().cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    @BeforeEach
    void artistWithAGallery() throws Exception {
        Database.clear(jdbc);
        get("/oauth2/authorization/google");
        long userId = jdbc.sql("SELECT id FROM users").query(Long.class).single();
        accounts.becomeArtist(userId);
        galleries.save(galleries.ofUser(userId).id(), new GalleryForm("A Gallery", "asha", null, null, null));
    }

    @Test
    void uploadBecomesADraft() throws Exception {
        var page = upload(browser, csrfToken(), 1000);

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.uri().getPath()).matches("/studio/works/\\d+");
        assertThat(jdbc.sql("SELECT cdn_video_id || ' ' || status FROM works").query(String.class).single())
                .startsWith("stub-").endsWith(" draft");
    }

    @Test
    void tooLargeAnUploadIsRefusedWithAReason() throws Exception {
        var page = upload(browser, csrfToken(), 100_000);

        assertThat(page.statusCode()).isEqualTo(413);
        assertThat(page.body()).contains("That file is too large");
        assertThat(count(jdbc, "works")).isZero();
    }

    @Test
    void uploadNeedsTheCsrfTokenAndASession() throws Exception {
        assertThat(upload(browser, "wrong", 1000).statusCode()).isEqualTo(403);
        assertThat(upload(HttpClient.newHttpClient(), csrfToken(), 1000).statusCode()).isEqualTo(403);
        assertThat(count(jdbc, "works")).isZero();
    }

    private String csrfToken() throws IOException, InterruptedException {
        var token = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(get("/studio/works/new").body());
        assertThat(token.find()).isTrue();
        return token.group(1);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return browser.send(HttpRequest.newBuilder(uri(path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> upload(HttpClient client, String csrf, int size)
            throws IOException, InterruptedException {
        String body = field("_csrf", csrf) + field("title", "River") + field("lengthMinutes", "12")
                + field("contextNote", "About a river.")
                + "--edge\r\nContent-Disposition: form-data; name=\"video\"; filename=\"river.mp4\"\r\n\r\n"
                + "\0\0\0\u0018ftypmp42" + "x".repeat(size) + "\r\n--edge--\r\n";
        return client.send(HttpRequest.newBuilder(uri("/studio/works"))
                .header("Content-Type", "multipart/form-data; boundary=edge")
                .header("Accept", "text/html")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.ISO_8859_1))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String field(String name, String value) {
        return "--edge\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
