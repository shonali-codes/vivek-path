package com.renaissancestreet;

import com.renaissancestreet.support.FakeGoogle;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Runs the app for a look around without Google credentials: "Sign in with Google" signs
 * you straight in as a made-up person. Lives in test code, so it can never be deployed.
 * Run with: ./mvnw spring-boot:test-run
 */
public class LocalStreet {

    public static void main(String[] args) {
        Map<String, Object> settings = new HashMap<>(new FakeGoogle().properties());
        settings.put("server.address", "127.0.0.1");
        settings.put("server.servlet.session.cookie.secure", "false");
        new SpringApplicationBuilder(RenaissanceStreetApplication.class)
                .profiles("test")
                .properties(settings)
                .run(args);
    }
}
