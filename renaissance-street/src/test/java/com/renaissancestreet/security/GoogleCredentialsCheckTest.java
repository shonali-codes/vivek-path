package com.renaissancestreet.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Runs against the real application.yml. */
class GoogleCredentialsCheckTest {

    final ApplicationContextRunner app = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
            .withUserConfiguration(GoogleCredentialsCheck.class);

    @Test
    void refusesToStartWithoutEitherCredential() {
        app.withPropertyValues("GOOGLE_CLIENT_SECRET=secret").run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("GOOGLE_CLIENT_ID"));
        app.withPropertyValues("GOOGLE_CLIENT_ID=id").run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("GOOGLE_CLIENT_SECRET"));
        app.withPropertyValues("GOOGLE_CLIENT_ID=id", "GOOGLE_CLIENT_SECRET=").run(context -> assertThat(context)
                .getFailure().rootCause().hasMessageContaining("GOOGLE_CLIENT_SECRET"));
    }

    @Test
    void startsWithBoth() {
        app.withPropertyValues("GOOGLE_CLIENT_ID=id", "GOOGLE_CLIENT_SECRET=secret")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
