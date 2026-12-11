package com.contentgrid.common.spring.autoconfigure.logging;

import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import com.contentgrid.common.logging.HttpAccessLog;
import org.apache.catalina.AccessLog;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

@ManagementContextConfiguration(value = ManagementContextType.CHILD, proxyBeanMethods = false)
@ConditionalOnWebApplication
@ConditionalOnClass({ConfigurableTomcatWebServerFactory.class, AccessLog.class,
        ContentGridStructuredLogFormatter.class, HttpAccessLog.class})
@ConditionalOnProperty(name = StructuredLoggingEnvironmentPostProcessor.ENABLED_PROPERTY, matchIfMissing = true)
class TomcatManagementAccessLoggingConfiguration {

    @Bean
    WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> contentgridTomcatManagementAccessLogCustomizer(
            Environment environment) {
        boolean enabled = environment.getProperty("contentgrid.logging.access.management.enabled", Boolean.class, false);
        return factory -> {
            if (enabled) {
                factory.addEngineValves(new TomcatHttpAccessLogValve(HttpAccessLog.Server.MANAGEMENT));
            }
        };
    }
}
