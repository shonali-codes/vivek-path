package com.renaissancestreet.video;

import static org.assertj.core.api.Assertions.assertThat;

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
        app.withPropertyValues("BUNNY_STREAM_LIBRARY_ID=42", "BUNNY_STREAM_API_KEY=key").run(context ->
                assertThat(context).hasSingleBean(BunnyStreamVideoStorage.class));
        app.withPropertyValues("BUNNY_STREAM_LIBRARY_ID=42").run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("BUNNY_STREAM_API_KEY"));
        app.withPropertyValues("BUNNY_STREAM_API_KEY=key").run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("BUNNY_STREAM_LIBRARY_ID"));
    }

    @Test
    void theStubMustBeAskedFor() {
        app.withPropertyValues("VIDEO_STORAGE=stub").run(context ->
                assertThat(context).hasSingleBean(LocalStubVideoStorage.class));
    }
}
