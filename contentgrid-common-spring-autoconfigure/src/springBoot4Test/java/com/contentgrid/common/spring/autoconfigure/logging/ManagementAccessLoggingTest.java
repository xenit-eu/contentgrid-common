package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = ManagementAccessLoggingTest.Application.class, webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.main.web-application-type=reactive",
                "server.address=127.0.0.1",
                "management.server.address=127.0.0.1",
                "management.server.port=0",
                "management.endpoints.web.exposure.include=info",
                "contentgrid.logging.access.management.enabled=true"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ManagementAccessLoggingTest {

    @LocalServerPort
    int mainPort;

    @LocalManagementPort
    int managementPort;

    @Autowired
    Environment environment;

    @Test
    void emitsStructuredAccessLogFromSeparateManagementServer() throws Exception {
        assertThat(this.environment.getProperty("logging.config"))
                .as("let Boot discover logback-test-spring.xml")
                .isNull();
        assertThat(this.managementPort).isNotEqualTo(this.mainPort);
        var events = new LinkedBlockingQueue<ILoggingEvent>();
        var appender = new AppenderBase<ILoggingEvent>() {
            @Override
            protected void append(ILoggingEvent event) {
                events.add(event);
            }
        };
        var logger = (Logger) LoggerFactory.getLogger("reactor.netty.http.server.AccessLog");
        appender.setContext(logger.getLoggerContext());
        appender.start();
        logger.addAppender(appender);
        try (var client = HttpClient.newHttpClient()) {
            String path = "/actuator/info";
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.managementPort + path))
                    .timeout(Duration.ofSeconds(10)).build();
            assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);

            // Netty emits the access event on its event loop after writing the response.
            var event = events.poll(10, TimeUnit.SECONDS);
            assertThat(event).as("access event from the management server").isNotNull();
            var formatter = new ContentGridStructuredLogFormatter(this.environment);
            var record = JsonMapper.builder().build().readTree(formatter.format(event));
            assertThat(record.path("type").asString()).isEqualTo("access");
            assertThat(record.path("server").asString()).isEqualTo("management");
            assertThat(record.path("requestUri").asString()).isEqualTo(path);
            assertThat(record.path("responseStatus").intValue()).isEqualTo(200);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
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
