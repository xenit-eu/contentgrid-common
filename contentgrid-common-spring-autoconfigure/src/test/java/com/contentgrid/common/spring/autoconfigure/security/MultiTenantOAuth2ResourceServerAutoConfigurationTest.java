package com.contentgrid.common.spring.autoconfigure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.Filter;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.NonNull;
import lombok.SneakyThrows;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableWebApplicationContext;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.config.BeanIds;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

class MultiTenantOAuth2ResourceServerAutoConfigurationTest {

    private static final OidcTestServer OIDC_SERVER = new OidcTestServer();

    @BeforeAll
    static void setup() {
        OIDC_SERVER.start();
    }

    @AfterAll
    static void close() {
        OIDC_SERVER.stop();
    }

    @BeforeEach
    void reset() {
        OIDC_SERVER.reset();
    }

    private WebApplicationContextRunner createContextRunner() {
        return new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        WebMvcAutoConfiguration.class,
                        TomcatServletWebServerAutoConfiguration.class,
                        DispatcherServletAutoConfiguration.class,
                        SecurityAutoConfiguration.class,
                        ServletWebSecurityAutoConfiguration.class,
                        OAuth2ResourceServerAutoConfiguration.class,
                        OAuth2ResourceServerWebSecurityAutoConfiguration.class,
                        MultiTenantOAuth2ResourceServerAutoConfiguration.class
                ));
    }

    @Test
    void singleTrustedJwtIssuer() {

        var rsaKey = genRsaKey();
        var issuer = OIDC_SERVER.setupRealmIssuer("my-issuer", rsaKey);

        this.createContextRunner()
                .withPropertyValues(
                        "contentgrid.security.oauth2.trusted-jwt-issuers[0]=%s".formatted(issuer))
                .withUserConfiguration(TestController.class)
                .run((context) -> {
                    assertThat(context)
                            .hasNotFailed()
                            .hasSingleBean(JwtIssuerAuthenticationManagerResolver.class);

                    assertThat(getBearerTokenFilter(context)).isNotNull();

                    var mvc = createMockMvc(context);

                    // happy path, valid JWT
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(rsaKey, issuer))))
                            .andExpect(status().isOk());

                    // missing authorization header
                    mvc.perform(get("/"))
                            .andExpect(status().isUnauthorized());

                    // JWT signed by unknown key
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(genRsaKey(), issuer))))
                            .andExpect(status().isUnauthorized());

                    // JWT signature from known/trusted issuer, but issuer claim is fake
                    var fakeIssuer = URI.create("https://evilissuer.com/fake-issuer");
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(genRsaKey(), fakeIssuer))))
                            .andExpect(status().isUnauthorized());

                });
    }

    @Test
    void multipleTrustedJwtIssuers() {

        var rsaKey1 = genRsaKey();
        var issuer1 = OIDC_SERVER.setupRealmIssuer("issuer-1", rsaKey1);

        var rsaKey2 = genRsaKey();
        var issuer2 = OIDC_SERVER.setupRealmIssuer("issuer-2", rsaKey2);

        this.createContextRunner()
                .withPropertyValues(
                        "contentgrid.security.oauth2.trusted-jwt-issuers[0]=%s".formatted(issuer1),
                        "contentgrid.security.oauth2.trusted-jwt-issuers[1]=%s".formatted(issuer2)
                )
                .withUserConfiguration(TestController.class)
                .run((context) -> {
                    assertThat(context)
                            .hasNotFailed()
                            .hasSingleBean(JwtIssuerAuthenticationManagerResolver.class)
                            .hasSingleBean(SecurityFilterChain.class);

                    assertThat(getBearerTokenFilter(context)).isNotNull();

                    var mvc = createMockMvc(context);

                    // happy path, valid JWT from issuer1
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(rsaKey1, issuer1))))
                            .andExpect(status().isOk());

                    // happy path, valid JWT from issuer2
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(rsaKey2, issuer2))))
                            .andExpect(status().isOk());

                    // expect HTTP 401 when mixing and matching
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(rsaKey1, issuer2))))
                            .andExpect(status().isUnauthorized());
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(rsaKey2, issuer1))))
                            .andExpect(status().isUnauthorized());

                    // JWT signed by unknown key
                    mvc.perform(get("/").header(HttpHeaders.AUTHORIZATION,
                                    "Bearer %s".formatted(jwt(genRsaKey(), issuer1))))
                            .andExpect(status().isUnauthorized());

                });
    }

    @Test
    void jwtSecurityFilterChainBacksOffWithUserDefinedSecurityFilterChain() {
        this.createContextRunner()
                .withPropertyValues(
                        "contentgrid.security.oauth2.trusted-jwt-issuers[0]=https://jwk-oidc-issuer-location.com")
                .withUserConfiguration(UserDefinedSecurityFilterChain.class)
                .run((context) -> {
                    assertThat(context)
                            .hasNotFailed()
                            .hasSingleBean(JwtIssuerAuthenticationManagerResolver.class)
                            .hasSingleBean(SecurityFilterChain.class)
                            .hasBean("userDefinedSecurityFilterChain")
                            .doesNotHaveBean("jwtIssuerSecurityFilterChain");
                });
    }


    @Test
    void conditionalOnTrustedJwtIssuersProperty() {
        this.createContextRunner().run((context) -> assertThat(context)
                .hasNotFailed()
                .hasSingleBean(MultiTenantOAuth2ResourceServerAutoConfiguration.class)
                .doesNotHaveBean(JwtIssuerAuthenticationManagerResolver.class)
                .doesNotHaveBean(JwtDecoder.class)

                .hasSingleBean(SecurityFilterChain.class)
        );
    }

    @Test
    void defaultResourceServerJwtIssuerUri() {
        this.createContextRunner()
                .withPropertyValues(
                        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://jwk-oidc-issuer-location.com")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    // our own auto-config was a no-op
                    assertThat(context)
                            .hasSingleBean(MultiTenantOAuth2ResourceServerAutoConfiguration.class)
                            .doesNotHaveBean(JwtIssuerAuthenticationManagerResolver.class);

                    // the spring oauth2 resource server autoconfiguration gets activated
                    assertThat(context)
                            .hasSingleBean(JwtDecoder.class)
                            .hasSingleBean(SecurityFilterChain.class);
                    assertThat(getBearerTokenFilter(context)).isNotNull();
                });
    }

    @Test
    void trustedJwtIssuersTakePrecedenceOverDefaultResourceServer() {
        this.createContextRunner()
                .withPropertyValues(
                        "contentgrid.security.oauth2.trusted-jwt-issuers[0]=https://jwk-oidc-issuer-location.com",
                        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://jwk-oidc-issuer-location.com")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(JwtDecoder.class)
                        .hasSingleBean(SecurityFilterChain.class)
                        .hasBean("jwtIssuerSecurityFilterChain"));
    }

    /**
     * The ordering is declared by class name, so the compiler does not notice when Spring Boot moves the class.
     */
    @Test
    void orderedBeforeResourceServerWebSecurityAutoConfiguration() {
        assertThat(MultiTenantOAuth2ResourceServerAutoConfiguration.class.getAnnotation(AutoConfiguration.class)
                .beforeName())
                .contains(OAuth2ResourceServerWebSecurityAutoConfiguration.class.getName());
    }

    private Filter getBearerTokenFilter(AssertableWebApplicationContext context) {
        FilterChainProxy filterChain = (FilterChainProxy) context.getBean(BeanIds.SPRING_SECURITY_FILTER_CHAIN);
        List<SecurityFilterChain> filterChains = filterChain.getFilterChains();
        List<Filter> filters = filterChains.get(0).getFilters();
        return filters.stream().filter((f) -> f instanceof BearerTokenAuthenticationFilter).findFirst().orElse(null);
    }

    private static MockMvc createMockMvc(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @RestController
    static class TestController {

        @GetMapping("/")
        ResponseEntity<?> root() {
            return ResponseEntity.ok(Map.of("test", "ok"));
        }
    }

    @Configuration
    static class UserDefinedSecurityFilterChain {

        @Bean
        SecurityFilterChain userDefinedSecurityFilterChain(HttpSecurity http) throws Exception {
            http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated());
            return http.build();
        }
    }

    static String jwt(@NonNull RSAKey rsaKey, @NonNull URI issuer) {
        return jwt(rsaKey, claims -> claims.issuer(issuer.toString()));
    }

    @SneakyThrows
    static String jwt(@NonNull RSAKey rsaKey, @NonNull Consumer<JWTClaimsSet.Builder> claimsCallback) {
        var claims = new JWTClaimsSet.Builder();
        claimsCallback.accept(claims);

        var jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(),
                claims.build()
        );
        jwt.sign(new RSASSASigner(rsaKey));
        return jwt.serialize();
    }

    @SneakyThrows
    static RSAKey genRsaKey() {
        return new RSAKeyGenerator(RSAKeyGenerator.MIN_KEY_SIZE_BITS).keyIDFromThumbprint(true).generate();
    }

}