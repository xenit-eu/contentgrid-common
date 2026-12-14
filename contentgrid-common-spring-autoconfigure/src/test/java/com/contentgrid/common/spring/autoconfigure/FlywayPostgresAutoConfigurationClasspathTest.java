package com.contentgrid.common.spring.autoconfigure;

import static com.contentgrid.common.spring.autoconfigure.TestApplication.filteringJar;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class FlywayPostgresAutoConfigurationClasspathTest {

    @Test
    void backsOffWithoutSpringBootFlyway() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FlywayPostgresAutoConfiguration.class))
                .withClassLoader(filteringJar("spring-boot-flyway"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean(FlywayPostgresAutoConfiguration.class));
    }
}
