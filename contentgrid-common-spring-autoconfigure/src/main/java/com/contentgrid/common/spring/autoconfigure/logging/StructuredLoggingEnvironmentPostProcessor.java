package com.contentgrid.common.spring.autoconfigure.logging;

import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.logging.logback.LogbackLoggingSystem;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

/**
 * Supplies logging defaults before logging is initialized.
 * <p>
 * Explicit application properties take precedence, and Boot still selects the Logback configuration and appenders.
 * No defaults are installed if the logging module is absent or {@value #ENABLED_PROPERTY} is set to a value
 * other than {@code true} (ignoring case).
 */
public class StructuredLoggingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String ENABLED_PROPERTY = "contentgrid.logging.enabled";

    private static final String CONSOLE_FORMAT_PROPERTY = "logging.structured.format.console";

    private static final String STRUCTURED_LOG_FORMATTER = "com.contentgrid.common.logging.ContentGridStructuredLogFormatter";

    private static final String DEFAULTS_PROPERTY_SOURCE = "contentgrid-logging-defaults";

    private static final String LOGBACK_LOGGER_CLASS = "ch.qos.logback.classic.Logger";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, @NonNull SpringApplication application) {
        // Match @ConditionalOnBooleanProperty(matchIfMissing = true).
        if (environment.containsProperty(ENABLED_PROPERTY)
                && !Boolean.parseBoolean(environment.getProperty(ENABLED_PROPERTY))) {
            return;
        }
        ClassLoader classLoader = application.getClassLoader();
        // The class is checked by name so an absent logging module cannot cause a linkage failure.
        if (!ClassUtils.isPresent(STRUCTURED_LOG_FORMATTER, classLoader)) {
            return;
        }
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("spring.main.banner-mode", "off");
        if (ClassUtils.isPresent(LOGBACK_LOGGER_CLASS, classLoader)
                && LoggingSystem.get(classLoader) instanceof LogbackLoggingSystem) {
            defaults.put(CONSOLE_FORMAT_PROPERTY, STRUCTURED_LOG_FORMATTER);
        }
        // Boot moves its programmatic defaults to the end after this callback. Supply only missing values.
        defaults.keySet().removeIf(environment::containsProperty);
        if (!defaults.isEmpty()) {
            environment.getPropertySources().addLast(new MapPropertySource(DEFAULTS_PROPERTY_SOURCE, defaults));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
