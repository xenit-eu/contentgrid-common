package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class NettyAccessLoggingAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(NettyAccessLoggingAutoConfiguration.class));

    @Test
    void backsOffWithoutBootNettySupport() {
        this.contextRunner.withClassLoader(new FilteredClassLoader("org.springframework.boot.reactor.netty"))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("accessLogServerCustomizer"));
    }
}
