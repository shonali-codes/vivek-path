package com.renaissancestreet.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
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

    private String store() throws IOException {
        String url = "http://localhost:" + bunny.getAddress().getPort();
        return new BunnyStreamVideoStorage(JsonMapper.shared(), url, "42", "secret-key")
                .store("River", new ByteArrayInputStream(VIDEO), VIDEO.length);
    }
}
