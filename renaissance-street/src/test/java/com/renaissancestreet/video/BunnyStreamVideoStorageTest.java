package com.renaissancestreet.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Checks what we send, against a stand-in that answers as Bunny's documentation describes. */
class BunnyStreamVideoStorageTest {

    static final String ID = "0b6f3c1e-58d1-4a0f-9d43-6c5a0a2f7b11";
    static final byte[] VIDEO = "video bytes".getBytes(StandardCharsets.UTF_8);

    final List<String> requests = new ArrayList<>();
    HttpServer bunny;
    String createAnswer = "{\"guid\":\"" + ID + "\",\"title\":\"River\"}";
    int uploadStatus = 200;

    @BeforeEach
    void start() throws IOException {
        bunny = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        bunny.createContext("/", exchange -> {
            var headers = exchange.getRequestHeaders();
            requests.add(String.join(" ", exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                    "key=" + headers.getFirst("AccessKey"), "length=" + headers.getFirst("Content-Length"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).strip());
            boolean upload = exchange.getRequestMethod().equals("PUT");
            byte[] answer = (exchange.getRequestMethod().equals("POST") ? createAnswer : "{\"success\":true}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(upload ? uploadStatus : 200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        bunny.start();
    }

    @AfterEach
    void stop() {
        bunny.stop(0);
    }

    @Test
    void createsTheVideoThenUploadsTheFileAndReturnsTheGuid() throws IOException {
        assertThat(store()).isEqualTo(ID);

        assertThat(requests).containsExactly(
                "POST /library/42/videos key=secret-key length=17 {\"title\":\"River\"}",
                "PUT /library/42/videos/" + ID + " key=secret-key length=11 video bytes");
    }

    @Test
    void failedUploadIsReportedAndCleanedUp() {
        uploadStatus = 500;

        assertThatThrownBy(this::store).isInstanceOf(IOException.class)
                .hasMessageContaining("500").hasMessageNotContaining("secret-key");
        assertThat(requests).last().asString().startsWith("DELETE /library/42/videos/" + ID);
    }

    @Test
    void anAnswerWithoutAnIdIsAFailure() {
        createAnswer = "{\"success\":false}";

        assertThatThrownBy(this::store).isInstanceOf(IOException.class).hasMessageContaining("video id");
        assertThat(requests).hasSize(1);
    }

    @Test
    void privatePlayerIsSignedShortLivedAndDoesNotStartByItself() throws Exception {
        String url = storage().privatePlayer(ID).orElseThrow().toString();

        var parts = Pattern.compile("https://iframe\\.mediadelivery\\.net/embed/42/" + ID
                + "\\?token=([0-9a-f]{64})&expires=(\\d+)&(.*)").matcher(url);
        assertThat(parts.matches()).isTrue();
        byte[] expected = MessageDigest.getInstance("SHA-256")
                .digest(("token-key" + ID + parts.group(2)).getBytes(StandardCharsets.UTF_8));
        assertThat(parts.group(1)).isEqualTo(HexFormat.of().formatHex(expected));
        assertThat(Long.parseLong(parts.group(2)) - Instant.now().getEpochSecond()).isBetween(7000L, 7200L);
        assertThat(parts.group(3).split("&")).contains("autoplay=false", "preload=false");
        assertThat(url).doesNotContain("token-key", "secret-key");
    }

    private BunnyStreamVideoStorage storage() {
        String url = "http://localhost:" + bunny.getAddress().getPort();
        return new BunnyStreamVideoStorage(JsonMapper.shared(), url, "42", "secret-key", "token-key");
    }

    private String store() throws IOException {
        return storage().store("River", new ByteArrayInputStream(VIDEO), VIDEO.length);
    }
}
