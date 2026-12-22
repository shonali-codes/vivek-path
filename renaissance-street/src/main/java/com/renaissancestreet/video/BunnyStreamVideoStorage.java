package com.renaissancestreet.video;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bunny.net Stream: create a video, then send the file to it. The keys stay on the server
 * and are never logged. See https://docs.bunny.net/stream/http-api
 */
class BunnyStreamVideoStorage implements VideoStorage {

    private static final Logger log = LoggerFactory.getLogger(BunnyStreamVideoStorage.class);
    private static final Duration QUICK = Duration.ofSeconds(30);
    private static final Duration PLAYER_LINK = Duration.ofHours(2);
    private static final Duration UPLOAD = Duration.ofHours(1);

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final JsonMapper json;
    private final String videos;
    private final String apiKey;
    private final String libraryId;
    private final String tokenKey;

    BunnyStreamVideoStorage(JsonMapper json, String baseUrl, String libraryId, String apiKey, String tokenKey) {
        this.json = json;
        this.videos = baseUrl + "/library/" + libraryId + "/videos";
        this.apiKey = apiKey;
        this.libraryId = libraryId;
        this.tokenKey = tokenKey;
    }

    @Override
    public String store(String title, InputStream video, long size) throws IOException {
        String id = create(title);
        try {
            send(request("/" + id, UPLOAD)
                    .header("Content-Type", "application/octet-stream")
                    .PUT(BodyPublishers.fromPublisher(BodyPublishers.ofInputStream(() -> video), size)));
        } catch (IOException e) {
            discard(id);
            throw e;
        }
        return id;
    }

    /**
     * Signed as in https://docs.bunny.net/stream/token-authentication. Bunny's player starts by itself
     * and preloads unless told not to.
     */
    @Override
    public Optional<URI> privatePlayer(String videoId) {
        long expires = Instant.now().plus(PLAYER_LINK).getEpochSecond();
        return Optional.of(URI.create("https://iframe.mediadelivery.net/embed/" + libraryId + "/" + videoId
                + "?token=" + sha256(tokenKey + videoId + expires) + "&expires=" + expires
                + "&autoplay=false&preload=false&rememberPosition=false"));
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String create(String title) throws IOException {
        BodyPublisher body = BodyPublishers.ofString(json.writeValueAsString(Map.of("title", title)));
        String response = send(request("", QUICK).header("Content-Type", "application/json").POST(body));
        try {
            return UUID.fromString(json.readTree(response).path("guid").asString()).toString();
        } catch (JacksonException | IllegalArgumentException e) {
            throw new IOException("Bunny Stream did not return a video id", e);
        }
    }

    /** Best effort: an empty video left behind is untidy, not harmful. */
    private void discard(String id) {
        try {
            send(request("/" + id, QUICK).DELETE());
        } catch (IOException e) {
            log.warn("Could not remove unfinished Bunny video {}: {}", id, e.getMessage());
        }
    }

    private HttpRequest.Builder request(String path, Duration timeout) {
        return HttpRequest.newBuilder(URI.create(videos + path))
                .timeout(timeout)
                .header("AccessKey", apiKey)
                .header("Accept", "application/json");
    }

    private String send(HttpRequest.Builder builder) throws IOException {
        HttpRequest request = builder.build();
        try {
            var response = http.send(request, BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IOException("Bunny Stream answered " + request.method() + " with " + response.statusCode());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while talking to Bunny Stream", e);
        }
    }
}
