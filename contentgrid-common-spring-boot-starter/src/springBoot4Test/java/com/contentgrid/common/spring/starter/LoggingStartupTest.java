package com.contentgrid.common.spring.starter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;

@ExtendWith(OutputCaptureExtension.class)
class LoggingStartupTest {

    @Test
    void boot4StarterWritesJsonToStdoutByDefault(CapturedOutput output, @TempDir Path tempDir) throws Exception {
        Path logFile = tempDir.resolve("service.log");
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        try (var context = application.run("--spring.application.name=logging-smoke", "--logging.file.name=" + logFile)) {
            LoggerFactory.getLogger(LoggingStartupTest.class).info("starter log marker");
        }

        assertThat(output.getOut().lines().filter(line -> line.contains("starter log marker")).toList())
                .singleElement().satisfies(line -> JSONAssert.assertEquals("""
                        {"type":"application","component":"logging-smoke","shortMessage":"starter log marker"}
                        """, line, JSONCompareMode.LENIENT));
        assertThat(output.getErr()).doesNotContain("starter log marker");
        assertThat(logFile).doesNotExist();
    }

    @Test
    void emptyConsoleFormatUsesBootsPlainLogging(CapturedOutput output) {
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        try (var context = application.run("--logging.structured.format.console=")) {
            LoggerFactory.getLogger(LoggingStartupTest.class).info("plain startup marker");
        }

        assertThat(output.getOut().lines().filter(line -> line.contains("plain startup marker")).toList())
                .singleElement().satisfies(line -> assertThat(line).doesNotStartWith("{"));
    }

    @Configuration(proxyBeanMethods = false)
    static class Application {
    }
}
