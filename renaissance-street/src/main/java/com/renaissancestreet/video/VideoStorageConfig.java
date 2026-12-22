package com.renaissancestreet.video;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;
import tools.jackson.databind.json.JsonMapper;

/** Exactly one storage, chosen by configuration. Any other value stops startup. */
@Configuration
class VideoStorageConfig {

    @Bean
    @ConditionalOnProperty(name = "street.video.storage", havingValue = "bunny")
    VideoStorage bunny(JsonMapper json,
                       @Value("${street.video.bunny.base-url}") String baseUrl,
                       @Value("${street.video.bunny.library-id}") String libraryId,
                       @Value("${street.video.bunny.api-key}") String apiKey,
                       @Value("${street.video.bunny.token-key}") String tokenKey) {
        Assert.isTrue(libraryId.matches("\\d+"), "BUNNY_STREAM_LIBRARY_ID must be the library's number");
        Assert.hasText(apiKey, "BUNNY_STREAM_API_KEY must be set");
        Assert.hasText(tokenKey, "BUNNY_STREAM_TOKEN_KEY must be set");
        return new BunnyStreamVideoStorage(json, baseUrl, libraryId, apiKey, tokenKey);
    }

    @Bean
    @ConditionalOnProperty(name = "street.video.storage", havingValue = "stub")
    VideoStorage stub() {
        return new LocalStubVideoStorage();
    }
}
