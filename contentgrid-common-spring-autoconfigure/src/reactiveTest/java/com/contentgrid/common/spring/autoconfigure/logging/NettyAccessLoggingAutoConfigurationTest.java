package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;

class NettyAccessLoggingAutoConfigurationTest {

    private final ReactiveWebApplicationContextRunner contextRunner = new ReactiveWebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NettyAccessLoggingAutoConfiguration.class))
            .withUserConfiguration(NettyManagementAccessLoggingConfiguration.class);

    @Test
    void installsBothCustomizersWithAConsumerLogbackConfiguration() {
        this.contextRunner.withPropertyValues("logging.config=classpath:logback-spring.xml")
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
    @ValueSource(strings = {"false", "off", "on", "unexpected"})
    void backsOffWhenContentGridLoggingIsDisabled(String enabled) {
        this.contextRunner.withPropertyValues("contentgrid.logging.enabled=" + enabled)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("accessLogServerCustomizer")
                        .doesNotHaveBean("managementAccessLogCustomizer"));
    }
}
