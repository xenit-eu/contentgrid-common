package com.contentgrid.common.spring.autoconfigure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentgrid.common.spring.autoconfigure.TestApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.web.server.servlet.context.ServletWebServerInitializedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * Verifies actuator endpoint security when the management server runs on a separate port.
 * <p>
 * When a separate management port is configured, network-level isolation protects it.
 * All configured actuator endpoints are accessible on the management port.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "spring.autoconfigure.exclude="+ TestApplication.AUTOCONF_DATABASE
})
class ActuatorEndpointSecuritySeparatePortTest {

    @LocalManagementPort
    int managementPort;

    @Autowired
    ManagementContext managementContext;

    RestTemplate restTemplate = new RestTemplate();

    @Test
    void healthEndpointIsAccessibleOnManagementPort() {
        ResponseEntity<String> response = restTemplate.getForEntity(
                "http://localhost:" + managementPort + "/actuator/health", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/prometheus", "/actuator/metrics"})
    void monitoringEndpointIsAccessibleFromNonLoopback(String path) throws Exception {
        MockMvcBuilders.webAppContextSetup(managementContext.webApplicationContext)
                .apply(springSecurity())
                .build()
                .perform(get(path).with(request -> {
                    request.setRemoteAddr("192.0.2.10");
                    return request;
                }))
                .andExpect(status().isOk());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ManagementContext {
        private WebApplicationContext webApplicationContext;

        @EventListener
        void captureManagementContext(ServletWebServerInitializedEvent event) {
            var context = event.getApplicationContext();
            if ("management".equals(context.getServerNamespace())) {
                webApplicationContext = context;
            }
        }
    }
}
