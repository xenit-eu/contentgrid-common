package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;

class NettyAccessLoggingAutoConfigurationTest {

    private final ReactiveWebApplicationContextRunner contextRunner = new ReactiveWebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NettyAccessLoggingAutoConfiguration.class))
            .withUserConfiguration(NettyManagementAccessLoggingConfiguration.class)
            .withPropertyValues(
                    "logging.config=classpath:com/contentgrid/common/logging/logback-spring.xml",
                    "logging.structured.format.console=com.contentgrid.common.logging.ContentGridStructuredLogFormatter");

    @ParameterizedTest
    @ValueSource(strings = {
            "classpath:com/contentgrid/common/logging/logback-spring.xml",
            "classpath:/com/contentgrid/common/logging/logback-spring.xml"
    })
    void installsBothCustomizersForPackagedStructuredLogging(String loggingConfig) {
        this.contextRunner.withPropertyValues("logging.config=" + loggingConfig)
                .run(context -> assertThat(context)
                        .hasBean("accessLogServerCustomizer").hasBean("managementAccessLogCustomizer"));
    }

    @Test
    void backsOffWithoutBootNettySupport() {
        this.contextRunner.withClassLoader(new FilteredClassLoader("org.springframework.boot.reactor.netty"))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("accessLogServerCustomizer")
                        .doesNotHaveBean("managementAccessLogCustomizer"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "logging.config=",
            "logging.config=classpath:/logback-spring.xml",
            "logging.structured.format.console=",
            "logging.structured.format.console=ecs",
            "contentgrid.logging.enabled=false"
    })
    void backsOffWithoutPackagedStructuredLogging(String override) {
        this.contextRunner.withPropertyValues(override)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("accessLogServerCustomizer")
                        .doesNotHaveBean("managementAccessLogCustomizer"));
    }

    @Test
    void backsOffWhenBootLoggingIsDisabled() {
        this.contextRunner.withSystemProperties(LoggingSystem.SYSTEM_PROPERTY + "=" + LoggingSystem.NONE)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("accessLogServerCustomizer")
                        .doesNotHaveBean("managementAccessLogCustomizer"));
    }
}
