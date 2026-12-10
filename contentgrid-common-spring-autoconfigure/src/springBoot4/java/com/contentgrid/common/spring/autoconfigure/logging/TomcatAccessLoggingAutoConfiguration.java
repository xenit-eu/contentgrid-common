package com.contentgrid.common.spring.autoconfigure.logging;

import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import com.contentgrid.common.logging.HttpAccessLog;
import org.apache.catalina.AccessLog;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/** Adds structured access logging to Boot's main embedded Tomcat server. */
@AutoConfiguration
@ConditionalOnWebApplication
@ConditionalOnClass({ConfigurableTomcatWebServerFactory.class, AccessLog.class,
        ContentGridStructuredLogFormatter.class, HttpAccessLog.class})
@ConditionalOnProperty(name = StructuredLoggingEnvironmentPostProcessor.ENABLED_PROPERTY, matchIfMissing = true)
public class TomcatAccessLoggingAutoConfiguration {

    @Bean
    WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> tomcatMainAccessLogCustomizer(Environment environment) {
        boolean enabled = environment.getProperty("contentgrid.logging.access.main.enabled", Boolean.class, false);
        return factory -> {
            if (enabled) {
                factory.addEngineValves(new TomcatHttpAccessLogValve(HttpAccessLog.Server.MAIN));
            }
        };
    }
}
