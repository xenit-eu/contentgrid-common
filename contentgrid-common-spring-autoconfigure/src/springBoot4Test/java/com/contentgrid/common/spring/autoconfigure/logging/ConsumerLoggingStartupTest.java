package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;

@ExtendWith(OutputCaptureExtension.class)
class ConsumerLoggingStartupTest {

    @Test
    void keepsTheConsumerLogbackConfiguration(CapturedOutput output) {
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        try (var context = application.run()) {
            assertThat(context.getEnvironment().getProperty("logging.config")).isNull();
            LoggerFactory.getLogger(ConsumerLoggingStartupTest.class).info("consumer startup marker");
        }

        // Match the pattern from the auto-discovered logback-spring.xml, not Boot's default or the packaged JSON.
        assertThat(output.getOut().lines().filter(line -> line.contains("consumer startup marker")).toList())
                .singleElement().satisfies(line ->
                        assertThat(line).endsWith("ConsumerLoggingStartupTest - consumer startup marker"));
    }

    @Configuration(proxyBeanMethods = false)
    static class Application {
    }
}
