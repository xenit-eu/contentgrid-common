package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import com.contentgrid.common.logging.HttpAccessLog;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

class TomcatAccessLoggingIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String MAIN_PATH = "/missing?value=a%2Bb";
    private static final String MANAGEMENT_PATH = "/actuator/info";
    private static final String FORWARDED_ADDRESS = "203.0.113.42";
    private static final String MAIN_ENABLED = "--contentgrid.logging.access.main.enabled=true";
    private static final String MANAGEMENT_ENABLED = "--contentgrid.logging.access.management.enabled=true";
    private static final AccessRecord MAIN_RECORD = new AccessRecord("main", "GET", MAIN_PATH, 404, FORWARDED_ADDRESS,
            "GET " + MAIN_PATH + " HTTP/1.1");
    private static final AccessRecord SHARED_MANAGEMENT_RECORD = new AccessRecord("main", "GET", MANAGEMENT_PATH, 200,
            "127.0.0.1", "GET " + MANAGEMENT_PATH + " HTTP/1.1");

    @ParameterizedTest(name = "{0}")
    @MethodSource("listenerSettings")
    void emitsAccessRecordsOnlyForEnabledListeners(String scenario, WebApplicationType type, boolean separateManagement,
            List<String> settings, List<AccessRecord> expected) throws Exception {
        assertAccessRecords(type, separateManagement, settings, expected);
    }

    @Test
    void nativeFileLogCoexistsWithStructuredAccessLogging(@TempDir Path directory) throws Exception {
        assertAccessRecords(WebApplicationType.SERVLET, false,
                List.of(MAIN_ENABLED, "--server.tomcat.accesslog.enabled=true", "--server.tomcat.accesslog.rotate=false",
                        "--server.tomcat.accesslog.directory=" + directory, "--server.tomcat.accesslog.prefix=tomcat-native",
                        "--server.tomcat.accesslog.suffix=.log"),
                List.of(MAIN_RECORD, SHARED_MANAGEMENT_RECORD));
        assertThat(Files.readString(directory.resolve("tomcat-native.log")))
                .contains("GET " + MAIN_PATH, "GET " + MANAGEMENT_PATH);
    }

    private static void assertAccessRecords(WebApplicationType type, boolean separateManagement,
            List<String> settings, List<AccessRecord> expected) throws Exception {
        var arguments = new ArrayList<>(List.of(
                "--server.address=127.0.0.1", "--server.port=0", "--server.forward-headers-strategy=native",
                "--management.endpoints.web.exposure.include=info"));
        arguments.addAll(settings);
        if (separateManagement) {
            arguments.addAll(List.of("--management.server.address=127.0.0.1", "--management.server.port=0"));
        }

        var events = new ConcurrentLinkedQueue<ILoggingEvent>();
        var appender = new AppenderBase<ILoggingEvent>() {
            @Override
            protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                events.add(event);
            }
        };
        var logger = (Logger) LoggerFactory.getLogger(HttpAccessLog.CONTENTGRID_ACCESS_LOGGER);
        var application = new SpringApplication(Application.class);
        application.setWebApplicationType(type);
        ContentGridStructuredLogFormatter formatter;
        try (var context = application.run(arguments.toArray(String[]::new))) {
            var environment = context.getEnvironment();
            int mainPort = environment.getRequiredProperty("local.server.port", Integer.class);
            int managementPort = separateManagement
                    ? environment.getRequiredProperty("local.management.port", Integer.class) : mainPort;
            if (separateManagement) {
                assertThat(managementPort).isNotEqualTo(mainPort);
            }
            formatter = new ContentGridStructuredLogFormatter(environment);
            appender.setContext(logger.getLoggerContext());
            appender.start();
            logger.addAppender(appender);
            try (var client = HttpClient.newHttpClient()) {
                assertThat(client.send(request(mainPort, MAIN_PATH).header("X-Forwarded-For", FORWARDED_ADDRESS).build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(404);
                assertThat(client.send(request(managementPort, MANAGEMENT_PATH).build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
            }
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        // Capture through the server shutdown so disabled-listener assertions do not depend on sleeps.
        assertThat(events).map(event -> accessRecord(formatter, event)).containsExactlyInAnyOrderElementsOf(expected);
    }

    private static Stream<Arguments> listenerSettings() {
        var management = new AccessRecord("management", "GET", MANAGEMENT_PATH, 200, "127.0.0.1",
                "GET " + MANAGEMENT_PATH + " HTTP/1.1");
        return Stream.of(
                Arguments.of("servlet main only", WebApplicationType.SERVLET, true,
                        List.of(MAIN_ENABLED), List.of(MAIN_RECORD)),
                Arguments.of("servlet management only", WebApplicationType.SERVLET, true,
                        List.of(MANAGEMENT_ENABLED), List.of(management)),
                Arguments.of("reactive main and management", WebApplicationType.REACTIVE, true,
                        List.of(MAIN_ENABLED, MANAGEMENT_ENABLED), List.of(MAIN_RECORD, management)),
                Arguments.of("shared port", WebApplicationType.SERVLET, false,
                        List.of(MAIN_ENABLED, MANAGEMENT_ENABLED), List.of(MAIN_RECORD, SHARED_MANAGEMENT_RECORD)),
                Arguments.of("aliases do not enable either listener", WebApplicationType.SERVLET, true,
                        List.of("--contentgrid.logging.access.main.enabled=on",
                                "--contentgrid.logging.access.management.enabled=1"), List.of()),
                Arguments.of("global opt-out", WebApplicationType.SERVLET, true,
                        List.of(MAIN_ENABLED, MANAGEMENT_ENABLED, "--contentgrid.logging.enabled=false"), List.of()),
                Arguments.of("global switch does not match", WebApplicationType.SERVLET, true,
                        List.of(MAIN_ENABLED, MANAGEMENT_ENABLED, "--contentgrid.logging.enabled=off"), List.of()));
    }

    private static HttpRequest.Builder request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .version(HttpClient.Version.HTTP_1_1).timeout(Duration.ofSeconds(10));
    }

    private static AccessRecord accessRecord(ContentGridStructuredLogFormatter formatter, ILoggingEvent event) {
        assertThat(event.getFormattedMessage()).isEqualTo("Unused");
        var record = JSON.readTree(formatter.format(event));
        assertThat(record.path("type").asString()).isEqualTo("access");
        assertThat(record.path("requestTime").isNumber()).isTrue();
        assertThat(record.path("requestTime").decimalValue()).isNotNegative();
        assertThat(record.path("thread").asString()).as("Tomcat completion thread")
                .isNotBlank().isEqualTo(event.getThreadName());
        return new AccessRecord(record.path("server").asString(), record.path("requestMethod").asString(),
                record.path("requestUri").asString(), record.path("responseStatus").intValue(),
                record.path("remoteAddr").asString(), record.path("request").asString());
    }

    private record AccessRecord(String server, String method, String uri, int status, String remoteAddr, String request) {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {
            "com.contentgrid.common.spring.autoconfigure.security.ContentgridCommonActuatorEndpointsWebSecurityAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.reactor.netty.autoconfigure.NettyReactiveWebServerAutoConfiguration",
            "org.springframework.boot.reactor.netty.autoconfigure.actuate.web.server.NettyReactiveManagementContextAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.reactive.ReactiveManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.reactive.ReactiveWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration"
    })
    static class Application {
    }
}
