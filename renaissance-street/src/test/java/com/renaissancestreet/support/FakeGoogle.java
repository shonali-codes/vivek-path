package com.renaissancestreet.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * A stand-in for Google's sign-in endpoints that signs real ID tokens, so the whole
 * login flow runs for real without the network. Test code only; never packaged.
 */
public class FakeGoogle {

    private static final String PROVIDER = "spring.security.oauth2.client.provider.google.";

    public volatile String sub = "google-asha";
    public volatile String email = "asha@example.com";
    public volatile String name = "Asha Rao";
    /** When set, replaces the nonce in the ID token, as a replayed token would. */
    public volatile String forgedNonce;
    /** When true, Google reports that the person cancelled. */
    public volatile boolean cancelled;

    private final HttpServer server;
    private final RSAKey key;
    private volatile String clientId;
    private volatile String nonce;

    public FakeGoogle() {
        try {
            key = new RSAKeyGenerator(2048).keyID("test").generate();
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException | JOSEException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/authorize", this::authorize);
        server.createContext("/token", this::token);
        server.createContext("/userinfo", exchange -> json(exchange, profile()));
        server.createContext("/jwks", exchange ->
                json(exchange, new JWKSet(key.toPublicJWK()).toJSONObject()));
        server.start();
    }

    /** Settings that point the app here instead of at Google. */
    public Map<String, Object> properties() {
        String base = "http://localhost:" + server.getAddress().getPort();
        return Map.of(
                PROVIDER + "authorization-uri", base + "/authorize",
                PROVIDER + "token-uri", base + "/token",
                PROVIDER + "user-info-uri", base + "/userinfo",
                PROVIDER + "jwk-set-uri", base + "/jwks");
    }

    public void reset() {
        sub = "google-asha";
        email = "asha@example.com";
        name = "Asha Rao";
        forgedNonce = null;
        cancelled = false;
    }

    private void authorize(HttpExchange exchange) throws IOException {
        var query = UriComponentsBuilder.fromUri(exchange.getRequestURI()).build(true).getQueryParams();
        clientId = query.getFirst("client_id");
        nonce = query.getFirst("nonce");
        String state = URLDecoder.decode(query.getFirst("state"), StandardCharsets.UTF_8);
        String back = URLDecoder.decode(query.getFirst("redirect_uri"), StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Location", back
                + (cancelled ? "?error=access_denied" : "?code=one-time-code")
                + "&state=" + URLEncoder.encode(state, StandardCharsets.UTF_8));
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    private void token(HttpExchange exchange) throws IOException {
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .audience(clientId)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)))
                .claim("nonce", forgedNonce != null ? forgedNonce : nonce);
        profile().forEach(claims::claim);
        var idToken = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims.build());
        try {
            idToken.sign(new RSASSASigner(key));
        } catch (JOSEException e) {
            throw new IOException(e);
        }
        json(exchange, Map.of("access_token", "access", "token_type", "Bearer", "expires_in", 3600,
                "scope", "openid email profile", "id_token", idToken.serialize()));
    }

    private Map<String, Object> profile() {
        Map<String, Object> profile = new HashMap<>();
        profile.put("sub", sub);
        if (email != null) {
            profile.put("email", email);
        }
        if (name != null) {
            profile.put("name", name);
        }
        return profile;
    }

    private static void json(HttpExchange exchange, Map<String, Object> body) throws IOException {
        byte[] bytes = JSONObjectUtils.toJSONString(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
