package com.contentgrid.common.spring.autoconfigure.logging;

import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.logging.logback.LogbackLoggingSystem;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Enables the ContentGrid Netty access-log customizers only with the packaged Logback setup. The access events carry
 * their request data in a typed value that the ContentGrid formatter knows how to render. A custom Logback file can
 * ignore the console-format property, so that property alone is not enough to enable the customizers.
 * <p>
 * When this condition does not match, neither listener's native Netty access logging is changed.
 */
final class OnPackagedStructuredLoggingCondition extends SpringBootCondition {

    @Override
    public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
        if (!usesPackagedConfiguration(context) || !StructuredLoggingEnvironmentPostProcessor.STRUCTURED_LOG_FORMATTER
                .equals(context.getEnvironment().getProperty(StructuredLoggingEnvironmentPostProcessor.CONSOLE_FORMAT_PROPERTY))) {
            return ConditionOutcome.noMatch("ContentGrid's packaged Logback configuration and formatter are required");
        }
        // Both properties can be set even when Boot's logging system is disabled or replaced.
        var classLoader = context.getClassLoader();
        if (classLoader == null || !(LoggingSystem.get(classLoader) instanceof LogbackLoggingSystem)) {
            return ConditionOutcome.noMatch("Boot's Logback logging system is not active");
        }
        return ConditionOutcome.match("ContentGrid's packaged structured Logback configuration is active");
    }

    private static boolean usesPackagedConfiguration(ConditionContext context) {
        var configured = context.getEnvironment().getProperty(StructuredLoggingEnvironmentPostProcessor.LOGGING_CONFIG_PROPERTY);
        if (configured == null) {
            return false;
        }
        var location = configured.strip();
        var loader = context.getResourceLoader();
        // Spring treats classpath: and classpath:/ as equivalent for the same resource.
        return location.startsWith(ResourceLoader.CLASSPATH_URL_PREFIX)
                && loader.getResource(StructuredLoggingEnvironmentPostProcessor.PACKAGED_LOGGING_CONFIGURATION)
                .equals(loader.getResource(location));
    }
}
