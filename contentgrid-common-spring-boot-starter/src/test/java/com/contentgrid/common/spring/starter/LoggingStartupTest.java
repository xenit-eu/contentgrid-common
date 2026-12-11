package com.contentgrid.common.spring.starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.logging.LogFile;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;

@ExtendWith(OutputCaptureExtension.class)
class LoggingStartupTest {

    private Properties originalSystemProperties;

    @BeforeEach
    void saveSystemProperties() {
        // Boot exports logging settings as JVM properties; don't carry them into the next startup test.
        this.originalSystemProperties = (Properties) System.getProperties().clone();
    }

    @AfterEach
    void restoreSystemProperties() {
        System.setProperties(this.originalSystemProperties);
    }

    @Test
    void boot4StarterWritesJsonToStdoutByDefault(CapturedOutput output) {
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        try (var context = application.run("--spring.application.name=logging-smoke")) {
            var environment = context.getEnvironment();
            assertThat(environment.getProperty("logging.config")).isNull();
            assertThat(LogFile.get(environment)).isNull();
            LoggerFactory.getLogger(LoggingStartupTest.class).info("starter log marker");
        }

        assertThat(output.getOut().lines().filter(line -> line.contains("starter log marker")).toList())
                .singleElement().satisfies(line -> JSONAssert.assertEquals("""
                        {"type":"application","component":"logging-smoke","shortMessage":"starter log marker"}
                        """, line, JSONCompareMode.LENIENT));
        assertThat(output.getErr()).doesNotContain("starter log marker");
    }

    @Test
    void programmaticDefaultsPreservePlainLoggingAndBanner(CapturedOutput output) {
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setDefaultProperties(Map.of(
                "logging.structured.format.console", "",
                "spring.main.banner-mode", "console"));
        try (var context = application.run()) {
            assertThat(context.getEnvironment().getProperty("logging.structured.format.console")).isEmpty();
            assertThat(context.getEnvironment().getProperty("spring.main.banner-mode")).isEqualTo("console");
            LoggerFactory.getLogger(LoggingStartupTest.class).info("plain startup marker");
        }

        assertThat(output.getOut()).contains(":: Spring Boot ::");
        assertThat(output.getOut().lines().filter(line -> line.contains("plain startup marker")).toList())
                .singleElement().satisfies(line -> assertThat(line).doesNotStartWith("{"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "off", "on", "unexpected"})
    void globalOptOutKeepsBootsLoggingAndBannerDefaults(String enabled, CapturedOutput output, @TempDir Path tempDir)
            throws IOException {
        Path logFile = tempDir.resolve("opt-out.log");
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        try (var context = application.run("--contentgrid.logging.enabled=" + enabled,
                "--logging.file.name=" + logFile)) {
            var environment = context.getEnvironment();
            assertThat(environment.getProperty("logging.config")).isNull();
            assertThat(environment.getProperty("logging.structured.format.console")).isNull();
            assertThat(environment.getProperty("spring.main.banner-mode")).isNull();
            LoggerFactory.getLogger(LoggingStartupTest.class).info("opt-out startup marker");
        }

        assertThat(output.getOut()).contains(":: Spring Boot ::");
        assertThat(output.getOut().lines().filter(line -> line.contains("opt-out startup marker")).toList())
                .singleElement().satisfies(line -> assertThat(line).doesNotStartWith("{"));
        assertThat(Files.readString(logFile)).contains("opt-out startup marker");
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "off"})
    void writesJsonOnlyToTheRequestedFileWhenConsoleIsDisabled(String disabled, CapturedOutput output,
            @TempDir Path tempDir) throws IOException {
        Path logFile = tempDir.resolve("console-disabled.log");
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        try (var context = application.run("--logging.console.enabled=" + disabled, "--logging.threshold.console=INFO",
                "--logging.file.name=" + logFile,
                "--logging.structured.format.file=com.contentgrid.common.logging.ContentGridStructuredLogFormatter")) {
            LoggerFactory.getLogger(LoggingStartupTest.class).info("file only marker");
        }

        assertThat(output.getOut()).doesNotContain("file only marker");
        assertThat(output.getErr()).doesNotContain("file only marker");
        assertThat(Files.readString(logFile).lines().filter(line -> line.contains("file only marker")).toList())
                .singleElement().satisfies(line -> JSONAssert.assertEquals("""
                        {"type":"application","shortMessage":"file only marker"}
                        """, line, JSONCompareMode.LENIENT));
    }

    @Configuration(proxyBeanMethods = false)
    static class Application {
    }
}
