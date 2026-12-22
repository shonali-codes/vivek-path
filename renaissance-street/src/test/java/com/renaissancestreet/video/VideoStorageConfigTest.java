package com.renaissancestreet.video;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/** Runs against the real application.yml. */
class VideoStorageConfigTest {

    final ApplicationContextRunner app = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withBean(JsonMapper.class, JsonMapper::shared)
            .withUserConfiguration(VideoStorageConfig.class);

    @Test
    void bunnyIsTheDefaultAndNeedsItsCredentials() {
        String[] all = {"BUNNY_STREAM_LIBRARY_ID=42", "BUNNY_STREAM_API_KEY=key", "BUNNY_STREAM_TOKEN_KEY=token"};
        app.withPropertyValues(all).run(context ->
                assertThat(context).hasSingleBean(BunnyStreamVideoStorage.class));
        for (String missing : all) {
            app.withPropertyValues(Stream.of(all).filter(one -> !one.equals(missing)).toArray(String[]::new))
                    .run(context -> assertThat(context).getFailure().rootCause()
                            .hasMessageContaining(missing.substring(0, missing.indexOf('='))));
        }
    }

    @Test
    void theStubMustBeAskedFor() {
        app.withPropertyValues("VIDEO_STORAGE=stub").run(context ->
                assertThat(context).hasSingleBean(LocalStubVideoStorage.class));
    }
}
