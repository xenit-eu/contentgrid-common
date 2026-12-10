package com.contentgrid.common.spring.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.io.support.SpringFactoriesLoader;

class Boot3LoggingRegistrationsTest {

    @Test
    void doesNotRegisterBoot4LoggingIntegration() {
        var classLoader = getClass().getClassLoader();
        var loggingPackage = "com.contentgrid.common.spring.autoconfigure.logging.";

        assertThat(ImportCandidates.load(AutoConfiguration.class, classLoader).getCandidates())
                .noneMatch(candidate -> candidate.startsWith(loggingPackage));
        assertThat(SpringFactoriesLoader.loadFactoryNames(EnvironmentPostProcessor.class, classLoader))
                .noneMatch(candidate -> candidate.startsWith(loggingPackage));
    }
}
