package com.contentgrid.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.LoggingEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ContentGridStructuredLogFormatterTest {

    private static final Instant EVENT_TIME = Instant.ofEpochMilli(1662025029085L);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void formatsApplicationFieldsAndKeepsContextSeparate() {
        var formatter = new ContentGridStructuredLogFormatter(
                new MockEnvironment().withProperty("spring.application.name", "gateway"));
        var event = event("com.example.Gateway", Level.WARN, "hello {}", null, "world");
        event.setMDCPropertyMap(Map.of("traceId", "mdc-trace", "severity", "not-a-level"));
        event.addKeyValuePair(new KeyValuePair("traceId", "event-trace"));
        event.addKeyValuePair(new KeyValuePair("attempt", 2));

        var json = readLine(formatter.format(event));

        assertThat(json.path("timestamp").isNumber()).isTrue();
        assertThat(json.path("timestamp").decimalValue()).isEqualByComparingTo("1662025029.085");
        assertThat(json.path("type").asString()).isEqualTo("application");
        assertThat(json.path("component").asString()).isEqualTo("gateway");
        assertThat(json.path("loggerName").asString()).isEqualTo("com.example.Gateway");
        assertThat(json.path("thread").asString()).isEqualTo("test-thread");
        assertThat(json.path("severity").asString()).isEqualTo("WARN");
        assertThat(json.path("shortMessage").asString()).isEqualTo("hello world");
        assertThat(json.path("fullMessage").asString()).isEqualTo("hello world");
        assertThat(json.path("context").path("traceId").asString()).isEqualTo("mdc-trace");
        assertThat(json.path("context").path("severity").asString()).isEqualTo("not-a-level");
        assertThat(json.path("context").path("attempt").intValue()).isEqualTo(2);
    }

    @Test
    void putsAMultilineMessageAndExceptionChainOnOneJsonLine() {
        var formatter = new ContentGridStructuredLogFormatter(new MockEnvironment());
        var failure = new IllegalStateException("boom", new IllegalArgumentException("cause"));
        failure.addSuppressed(new UnsupportedOperationException("suppressed"));
        String message = "failed: \"input\"\nsecond line";
        var event = event("com.example.Gateway", Level.ERROR, message, failure);

        var json = readLine(formatter.format(event));

        assertThat(json.has("component")).isFalse();
        assertThat(json.path("shortMessage").asString()).isEqualTo(message);
        assertThat(json.path("fullMessage").asString()).startsWith(message + "\n")
                .contains("IllegalStateException: boom", "Caused by: java.lang.IllegalArgumentException: cause",
                        "Suppressed: java.lang.UnsupportedOperationException: suppressed");
        assertThat(json.propertyNames()).doesNotContain("sourceClassName", "sourceLineNumber", "sourceMethodName");
    }

    @Test
    void formatsAccessEventsWithoutNettyAndOmitsUnavailableOptionalFields() {
        var formatter = new ContentGridStructuredLogFormatter(new MockEnvironment());
        var event = event(HttpAccessLog.CONTENTGRID_ACCESS_LOGGER, Level.INFO, "HTTP access", null);
        event.addKeyValuePair(new KeyValuePair("contentgrid.access", accessLog()));

        var json = readLine(formatter.format(event));

        assertThat(json.path("type").asString()).isEqualTo("access");
        assertThat(json.path("server").asString()).isEqualTo("main");
        assertThat(json.path("timestamp").decimalValue()).isEqualByComparingTo("1662025029.085");
        assertThat(json.path("requestTime").decimalValue()).isEqualByComparingTo("1.021");
        assertThat(json.path("responseStatus").intValue()).isEqualTo(503);
        assertThat(json.path("requestMethod").asString()).isEqualTo("GET");
        assertThat(json.path("requestUri").asString()).isEqualTo("/hello?name=world");
        assertThat(json.propertyNames()).doesNotContain("request", "remoteAddr", "loggerName", "shortMessage");
    }

    @Test
    void treatsAPositionalAccessLogArgumentAsAnApplicationEvent() {
        var formatter = new ContentGridStructuredLogFormatter(new MockEnvironment());
        var event = event(HttpAccessLog.CONTENTGRID_ACCESS_LOGGER, Level.INFO, "{}", null, accessLog());

        assertThat(readLine(formatter.format(event)).path("type").asString()).isEqualTo("application");
    }

    @Test
    void keepsEventsFromOtherLoggersAsApplicationEventsEvenWithTheAccessKey() {
        var formatter = new ContentGridStructuredLogFormatter(new MockEnvironment());
        var event = event("com.example.Gateway", Level.INFO, "HTTP access", null);
        event.addKeyValuePair(new KeyValuePair("contentgrid.access", accessLog()));

        assertThat(readLine(formatter.format(event)).path("type").asString()).isEqualTo("application");
    }

    private static HttpAccessLog accessLog() {
        return new HttpAccessLog(new BigDecimal("1662025028.064"), new BigDecimal("1.021"),
                503, "GET", "/hello?name=world", null, null);
    }

    private static LoggingEvent event(String logger, Level level, String message, Throwable failure, Object... args) {
        var event = new LoggingEvent(null, (Logger) LoggerFactory.getLogger(logger), level, message, failure, args);
        event.setInstant(EVENT_TIME);
        event.setThreadName("test-thread");
        return event;
    }

    private static JsonNode readLine(String output) {
        assertThat(output).endsWith("\n");
        assertThat(output.lines().toList()).hasSize(1);
        return JSON.readTree(output);
    }
}
