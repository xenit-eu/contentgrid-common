package com.contentgrid.common.spring.autoconfigure.logging;

import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import com.contentgrid.common.logging.HttpAccessLog;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.reactor.netty.NettyReactiveWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import reactor.netty.http.server.HttpServer;

@ManagementContextConfiguration(value = ManagementContextType.CHILD, proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnClass({NettyReactiveWebServerFactory.class, HttpServer.class, ContentGridStructuredLogFormatter.class,
        HttpAccessLog.class})
@ConditionalOnBooleanProperty(name = StructuredLoggingEnvironmentPostProcessor.ENABLED_PROPERTY, matchIfMissing = true)
class NettyManagementAccessLoggingConfiguration {

    @Bean
    WebServerFactoryCustomizer<NettyReactiveWebServerFactory> managementAccessLogCustomizer(Environment environment) {
        boolean enabled = Boolean.parseBoolean(
                environment.getProperty("contentgrid.logging.access.management.enabled"));
        return factory -> factory.addServerCustomizers(server ->
                NettyHttpAccessLog.configure(server, enabled, HttpAccessLog.Server.MANAGEMENT));
    }
}
