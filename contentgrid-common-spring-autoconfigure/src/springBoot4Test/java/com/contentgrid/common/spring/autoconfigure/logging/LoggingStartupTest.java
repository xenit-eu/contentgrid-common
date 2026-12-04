package com.contentgrid.common.spring.autoconfigure.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.contentgrid.common.logging.ContentGridStructuredLogFormatter;
import java.io.File;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.reactor.netty.NettyServerCustomizer;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.HttpHandler;
import reactor.core.publisher.Mono;
import reactor.netty.http.server.logging.AccessLog;
import tools.jackson.databind.json.JsonMapper;

class LoggingStartupTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String REQUEST_URI = "/test?filter=%7Bvalue%7D";
    private static final String MANAGEMENT_URI = "/actuator/health?probe=management";
    private static final String MANAGEMENT_ACCESS_LOG_ENABLED = "--contentgrid.logging.access.management.enabled=true";
    private static final String ACCESS_LOG_ENABLED = "-Dreactor.netty.http.server.accessLogEnabled=true";

    @TempDir
    Path tempDir;

    @Test
    void writesOneAccessRecordWithCompletionTimestampAndRequestDuration() throws Exception {
        Path logFile = this.tempDir.resolve("service.log");
        String stdout = run("netty", false, false, List.of(ACCESS_LOG_ENABLED),
                "--logging.file.name=" + logFile, MANAGEMENT_ACCESS_LOG_ENABLED);
        var records = stdout.lines().map(JSON::readTree).toList();
        var responseLog = records.stream()
                .filter(record -> record.path("shortMessage").asString().equals("writing response"))
                .findFirst().orElseThrow();

        assertThat(records).filteredOn(record -> record.path("type").asString().equals("access"))
                .singleElement().satisfies(access -> {
                    assertThat(access.path("timestamp").decimalValue())
                            .isGreaterThanOrEqualTo(responseLog.path("timestamp").decimalValue());
                    assertThat(access.path("component").asString()).isEqualTo("logging-smoke");
                    assertThat(access.path("server").asString()).isEqualTo("main");
                    assertThat(access.path("requestTime").decimalValue()).isGreaterThanOrEqualTo(new BigDecimal("0.200"));
                    assertThat(access.path("responseStatus").intValue()).isEqualTo(202);
                    assertThat(access.path("requestMethod").asString()).isEqualTo("GET");
                    assertThat(access.path("requestUri").asString()).isEqualTo(REQUEST_URI);
                    assertThat(access.path("remoteAddr").asString()).isEqualTo("203.0.113.7");
                });
        assertThat(logFile).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true", "true,true"})
    void logsMainAndManagementPortsIndependently(boolean mainEnabled, boolean managementEnabled) throws Exception {
        var jvmArgs = mainEnabled ? List.of(ACCESS_LOG_ENABLED) : List.<String>of();
        var appArgs = managementEnabled ? new String[] { MANAGEMENT_ACCESS_LOG_ENABLED } : new String[0];
        var records = run("netty-ports", false, false, jvmArgs, appArgs).lines().map(JSON::readTree).toList();
        var expected = new ArrayList<Tuple>();
        if (mainEnabled) {
            expected.add(tuple("main", REQUEST_URI, 202));
        }
        if (managementEnabled) {
            expected.add(tuple("management", MANAGEMENT_URI, 200));
        }

        assertThat(records).filteredOn(record -> record.path("type").asString().equals("access"))
                .extracting(record -> record.path("server").asString(), record -> record.path("requestUri").asString(),
                        record -> record.path("responseStatus").intValue())
                .containsExactlyInAnyOrderElementsOf(expected);
        assertThat(records).noneMatch(record -> record.path("loggerName").asString()
                .equals("reactor.netty.http.server.AccessLog"));
    }

    @Test
    void leavesExistingNettyAccessLoggingAloneWhenNotEnabled() throws Exception {
        String stdout = run("customizer", false, false, List.of());

        assertThat(stdout.lines().map(JSON::readTree).toList())
                .filteredOn(record -> record.path("loggerName").asString().equals("reactor.netty.http.server.AccessLog"))
                .singleElement().satisfies(record -> {
                    assertThat(record.path("type").asString()).isEqualTo("application");
                    assertThat(record.path("shortMessage").asString()).isEqualTo("existing access log: " + REQUEST_URI);
                });
    }

    @Test
    void preservesProgrammaticApplicationDefaultsThroughStartup() throws Exception {
        String stdout = run("defaults", false, false, List.of());

        assertThat(stdout).contains(":: Spring Boot ::");
        assertThat(stdout.lines().filter(line -> line.startsWith("{")).map(JSON::readTree).toList())
                .anySatisfy(record -> {
                    assertThat(record.path("ecs").has("version")).isTrue();
                    assertThat(record.path("message").asString()).isEqualTo("console format=ecs, banner=console");
                });
    }

    @Test
    void leavesConsumerLogbackConfigurationInPlace() throws Exception {
        String stdout = run("application", true, false, List.of());

        assertThat(stdout)
                .contains(" - console format=" + ContentGridStructuredLogFormatter.class.getName() + ", banner=off")
                .doesNotContain("\"type\":\"application\"");
    }

    @Test
    void optsOutOfStructuredLoggingWithoutDisablingNativeNettyAccessLogging() throws Exception {
        String stdout = run("netty-ports", false, false, List.of(ACCESS_LOG_ENABLED),
                "--contentgrid.logging.enabled=false", MANAGEMENT_ACCESS_LOG_ENABLED);

        assertThat(stdout).contains(":: Spring Boot ::", "console format=null, banner=null")
                .doesNotContain("\"type\":\"application\"", "\"type\":\"access\"");
        assertThat(stdout.lines().filter(line -> line.contains("reactor.netty.http.server.AccessLog")).toList())
                .hasSize(2)
                .anyMatch(line -> line.contains("GET " + REQUEST_URI + " HTTP/1.1"))
                .anyMatch(line -> line.contains("GET " + MANAGEMENT_URI + " HTTP/1.1"))
                .noneMatch(line -> line.contains("HttpAccessLog["));
    }

    @Test
    void startsNormallyWithoutTheOptionalLoggingModule() throws Exception {
        String stdout = run("netty", false, true, List.of(ACCESS_LOG_ENABLED));

        assertThat(stdout).contains(":: Spring Boot ::", "console format=null, banner=null")
                .doesNotContain("\"type\":\"application\"", "\"type\":\"access\"");
    }

    // Fork to observe Boot's real logging startup without changing the Gradle worker's logger or JVM flags.
    private String run(String mode, boolean consumerConfiguration, boolean omitLogging, List<String> jvmArgs,
            String... appArgs) throws Exception {
        Path testResources = Path.of(getClass().getResource("/logback-test.xml").toURI()).getParent();
        Path loggingModule = Path.of(ContentGridStructuredLogFormatter.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        var classpath = Arrays.stream(System.getProperty("loggingTest.classpath").split(Pattern.quote(File.pathSeparator)))
                .map(Path::of)
                .filter(path -> consumerConfiguration || !path.equals(testResources))
                .filter(path -> !omitLogging || !path.equals(loggingModule))
                .map(Path::toString)
                .toList();
        var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.addAll(jvmArgs);
        command.addAll(List.of("-cp", String.join(File.pathSeparator, classpath), Application.class.getName(), mode));
        command.addAll(List.of(appArgs));

        Path stdout = this.tempDir.resolve("stdout");
        Path stderr = this.tempDir.resolve("stderr");
        Process process = new ProcessBuilder(command).redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start();
        try {
            assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("Boot application exited").isTrue();
            String output = Files.readString(stdout);
            String errors = Files.readString(stderr);
            assertThat(process.exitValue()).as("stdout:%n%s%nstderr:%n%s", output, errors).isZero();
            assertThat(errors).doesNotContain("\"type\":\"application\"", "\"type\":\"access\"");
            return output;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.reactive.ReactiveManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.reactive.ReactiveWebSecurityAutoConfiguration",
            "org.springframework.boot.tomcat.autoconfigure.actuate.web.server.TomcatReactiveManagementContextAutoConfiguration"
    })
    static class Application {

        private static final Logger LOG = LoggerFactory.getLogger(Application.class);

        public static void main(String[] args) throws Exception {
            String mode = args[0];
            boolean separatePorts = mode.equals("netty-ports");
            boolean netty = separatePorts || mode.equals("netty") || mode.equals("customizer");
            var application = new SpringApplication(Application.class);
            application.setWebApplicationType(netty ? WebApplicationType.REACTIVE : WebApplicationType.NONE);
            if (mode.equals("customizer")) {
                application.addPrimarySources(List.of(ExistingAccessLogging.class));
            }
            if (mode.equals("defaults")) {
                application.setDefaultProperties(Map.of(
                        "spring.main.banner-mode", "console", "logging.structured.format.console", "ecs"));
            }
            var arguments = new ArrayList<>(List.of("--spring.application.name=logging-smoke", "--server.port=0",
                    "--server.forward-headers-strategy=native"));
            if (separatePorts) {
                arguments.add("--management.server.port=0");
            }
            arguments.addAll(Arrays.asList(args).subList(1, args.length));
            try (var context = application.run(arguments.toArray(String[]::new))) {
                var environment = context.getEnvironment();
                LOG.info("console format={}, banner={}", environment.getProperty("logging.structured.format.console"),
                        environment.getProperty("spring.main.banner-mode"));
                if (netty) {
                    int port = ((WebServerApplicationContext) context).getWebServer().getPort();
                    try (var client = HttpClient.newHttpClient()) {
                        request(client, port, REQUEST_URI, 202);
                        if (separatePorts) {
                            int managementPort = environment.getRequiredProperty("local.management.port", Integer.class);
                            if (managementPort == port) {
                                throw new IllegalStateException("Expected a separate management port");
                            }
                            request(client, managementPort, MANAGEMENT_URI, 200);
                        }
                    }
                }
            }
        }

        private static void request(HttpClient client, int port, String uri, int expectedStatus) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + uri))
                    .header("Forwarded", "for=203.0.113.7")
                    .timeout(Duration.ofSeconds(5)).build();
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status != expectedStatus) {
                throw new IllegalStateException("Expected " + expectedStatus + " for " + uri + ", received " + status);
            }
        }

        @Bean
        HttpHandler httpHandler() {
            return (request, response) -> Mono.delay(Duration.ofMillis(200)).then(Mono.defer(() -> {
                LOG.info("writing response");
                response.setStatusCode(HttpStatus.ACCEPTED);
                return response.setComplete();
            }));
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class ExistingAccessLogging {

        @Bean
        @Order(-1)
        NettyServerCustomizer existingAccessLog() {
            return server -> server.accessLog(true, args -> AccessLog.create("existing access log: {}", args.uri()));
        }
    }
}
