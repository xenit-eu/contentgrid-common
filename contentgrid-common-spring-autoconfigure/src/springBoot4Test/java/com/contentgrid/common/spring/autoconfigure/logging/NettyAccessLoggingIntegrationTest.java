package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import com.contentgrid.common.logging.HttpAccessLog;
import io.netty.channel.Channel;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import reactor.netty.http.server.HttpServer;
import tools.jackson.databind.json.JsonMapper;

class NettyAccessLoggingIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @ParameterizedTest(name = "main={0}, management={1}")
    @MethodSource("listenerSettings")
    void emitsAccessRecordsOnlyForEnabledListeners(String main, String management, List<AccessRecord> expected)
            throws Exception {
        var events = new ConcurrentLinkedQueue<ILoggingEvent>();
        var appender = new AppenderBase<ILoggingEvent>() {
            @Override
            protected void append(ILoggingEvent event) {
                events.add(event);
            }
        };
        var structuredLogger = (Logger) LoggerFactory.getLogger(HttpAccessLog.CONTENTGRID_ACCESS_LOGGER);
        var nativeLogger = (Logger) LoggerFactory.getLogger("reactor.netty.http.server.AccessLog");
        ContentGridStructuredLogFormatter formatter;
        try (var context = new SpringApplication(Application.class).run(
                "--spring.main.web-application-type=reactive",
                "--server.address=127.0.0.1",
                "--server.port=0",
                "--management.server.address=127.0.0.1",
                "--management.server.port=0",
                "--management.endpoints.web.exposure.include=info",
                "--contentgrid.logging.access.main.enabled=" + main,
                "--contentgrid.logging.access.management.enabled=" + management)) {
            var environment = context.getEnvironment();
            int mainPort = environment.getRequiredProperty("local.server.port", Integer.class);
            int managementPort = environment.getRequiredProperty("local.management.port", Integer.class);
            assertThat(managementPort).isNotEqualTo(mainPort);
            formatter = new ContentGridStructuredLogFormatter(environment);
            appender.setContext(structuredLogger.getLoggerContext());
            appender.start();
            structuredLogger.addAppender(appender);
            nativeLogger.addAppender(appender);
            try (var client = HttpClient.newHttpClient()) {
                assertThat(getStatus(client, mainPort, "/missing")).isEqualTo(404);
                assertThat(getStatus(client, managementPort, "/actuator/info")).isEqualTo(200);
            }
        } finally {
            structuredLogger.detachAppender(appender);
            nativeLogger.detachAppender(appender);
            appender.stop();
        }

        // Keep capturing through server shutdown, so silence on a disabled port needs no fixed delay.
        assertThat(events).map(event -> accessRecord(formatter, event)).containsExactlyInAnyOrderElementsOf(expected);
    }

    private static Stream<Arguments> listenerSettings() {
        var main = new AccessRecord("main", "/missing", 404);
        var management = new AccessRecord("management", "/actuator/info", 200);
        return Stream.of(
                Arguments.of("false", "false", List.of()),
                Arguments.of("true", "false", List.of(main)),
                Arguments.of("false", "true", List.of(management)),
                Arguments.of("TRUE", "TrUe", List.of(main, management)),
                Arguments.of("on", "1", List.of()),
                Arguments.of("unexpected", "unexpected", List.of()));
    }

    @Test
    void disablesAccessLoggingOnAnAlreadyEnabledNettyServer() throws Exception {
        var accessLogCalled = new AtomicBoolean();
        var channel = new AtomicReference<Channel>();
        var server = HttpServer.create().host("127.0.0.1").port(0)
                .accessLog(true, args -> {
                    accessLogCalled.set(true);
                    return null;
                })
                .doOnConnection(connection -> channel.set(connection.channel()))
                .handle((request, response) -> response.status(204).send());

        // Seed the same enabled setting as Netty's JVM default without changing JVM-wide state.
        var bound = NettyHttpAccessLog.configure(server, false, HttpAccessLog.Server.MAIN).bindNow(Duration.ofSeconds(10));
        try (var client = HttpClient.newHttpClient()) {
            assertThat(getStatus(client, bound.port(), "/")).isEqualTo(204);
            // Wait for Netty's response-write callback on the server connection before checking for silence.
            channel.get().eventLoop().submit(() -> {}).get(10, TimeUnit.SECONDS);
            assertThat(accessLogCalled).isFalse();
        } finally {
            bound.disposeNow(Duration.ofSeconds(10));
        }
    }

    private static int getStatus(HttpClient client, int port, String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10)).build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static AccessRecord accessRecord(ContentGridStructuredLogFormatter formatter, ILoggingEvent event) {
        var record = JSON.readTree(formatter.format(event));
        assertThat(record.path("type").asString()).isEqualTo("access");
        assertThat(record.has("thread")).isFalse();
        return new AccessRecord(record.path("server").asString(), record.path("requestUri").asString(),
                record.path("responseStatus").intValue());
    }

    private record AccessRecord(String server, String uri, int status) {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.reactive.ReactiveManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.reactive.ReactiveWebSecurityAutoConfiguration",
            "org.springframework.boot.tomcat.autoconfigure.actuate.web.server.TomcatReactiveManagementContextAutoConfiguration"
    })
    static class Application {
    }
}
