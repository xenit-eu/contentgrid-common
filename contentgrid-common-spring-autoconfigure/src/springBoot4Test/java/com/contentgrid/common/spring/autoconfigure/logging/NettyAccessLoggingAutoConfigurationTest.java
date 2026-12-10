package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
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

    @Test
    void backsOffWhenContentGridLoggingIsDisabled() {
        this.contextRunner.withPropertyValues("contentgrid.logging.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("accessLogServerCustomizer")
                        .doesNotHaveBean("managementAccessLogCustomizer"));
    }
}
