package com.contentgrid.common.spring.autoconfigure.logging;

import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import com.contentgrid.common.logging.HttpAccessLog;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.reactor.netty.NettyServerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import reactor.netty.http.server.HttpServer;

/**
 * Adds structured access logging to Boot's main Reactor Netty web server.
 * <p>
 * Access logging stays off unless {@code contentgrid.logging.access.main.enabled} is {@code true}.
 */
@AutoConfiguration
@ConditionalOnClass({NettyServerCustomizer.class, HttpServer.class, ContentGridStructuredLogFormatter.class,
        HttpAccessLog.class})
@ConditionalOnBooleanProperty(name = StructuredLoggingEnvironmentPostProcessor.ENABLED_PROPERTY, matchIfMissing = true)
public class NettyAccessLoggingAutoConfiguration {

    @Bean
    NettyServerCustomizer accessLogServerCustomizer(Environment environment) {
        boolean enabled = Boolean.parseBoolean(
                environment.getProperty("contentgrid.logging.access.main.enabled"));
        return server -> NettyHttpAccessLog.configure(server, enabled, HttpAccessLog.Server.MAIN);
    }
}
