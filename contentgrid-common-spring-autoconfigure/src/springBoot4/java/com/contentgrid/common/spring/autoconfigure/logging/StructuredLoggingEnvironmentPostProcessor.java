package com.contentgrid.common.spring.autoconfigure.logging;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

/**
 * Supplies logging defaults before logging is initialized.
 * <p>
 * The defaults are added as the lowest-priority property source so explicit application properties win. A consumer
 * Logback configuration resource is never replaced by the packaged configuration. No defaults are installed if the
 * logging module is absent or {@value #ENABLED_PROPERTY} is {@code false}.
 */
public class StructuredLoggingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String ENABLED_PROPERTY = "contentgrid.logging.enabled";

    static final String LOGGING_CONFIG_PROPERTY = "logging.config";

    static final String CONSOLE_FORMAT_PROPERTY = "logging.structured.format.console";

    static final String STRUCTURED_LOG_FORMATTER = "com.contentgrid.common.logging.ContentGridStructuredLogFormatter";

    static final String PACKAGED_LOGGING_CONFIGURATION =
            "classpath:com/contentgrid/common/logging/logback-spring.xml";

    private static final String DEFAULTS_PROPERTY_SOURCE = "contentgrid-logging-defaults";

    private static final String LOGBACK_LOGGER_CLASS = "ch.qos.logback.classic.Logger";

    private static final List<String> STANDARD_LOGGING_CONFIGURATIONS = List.of(
            "logback-test.xml", "logback-test-spring.xml", "logback.xml", "logback-spring.xml");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, @NonNull SpringApplication application) {
        if ("false".equalsIgnoreCase(environment.getProperty(ENABLED_PROPERTY))) {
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
                && org.springframework.boot.logging.LoggingSystem.get(classLoader)
                        instanceof org.springframework.boot.logging.logback.LogbackLoggingSystem) {
            defaults.put(CONSOLE_FORMAT_PROPERTY, STRUCTURED_LOG_FORMATTER);
            // Boot treats an explicitly empty format as plain logging. The packaged XML requires a formatter.
            if (!"".equals(environment.getProperty(CONSOLE_FORMAT_PROPERTY))
                    && !hasConsumerLoggingConfiguration(classLoader)) {
                defaults.put(LOGGING_CONFIG_PROPERTY, PACKAGED_LOGGING_CONFIGURATION);
            }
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

    private static boolean hasConsumerLoggingConfiguration(ClassLoader classLoader) {
        return STANDARD_LOGGING_CONFIGURATIONS.stream()
                .anyMatch(configuration -> classLoader.getResource(configuration) != null);
    }
}
