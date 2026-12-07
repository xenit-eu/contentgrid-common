# ContentGrid common

This library provides common conventions for ContentGrid Spring Boot applications.

## Usage

This library is published for Spring Boot 3 and 4. When depending on this library, you need to select the correct
variant.

```groovy
dependencies {
    implementation('com.contentgrid.common:contentgrid-common-spring-boot-starter') {
        capabilities {
            requireFeature('spring-boot-4')
        }
    }
}
```

## Conventions

### Structured logging

The Spring Boot 4 variant of `contentgrid-common-spring-boot-starter` configures stdout-only newline-delimited JSON
logging for services using Logback. No additional dependency is needed. The Boot 3 starter is unchanged.

Set `contentgrid.logging.enabled=false` to opt out of the ContentGrid logging defaults and structured Netty access logging.

The Boot 4 starter supplies these defaults before logging is initialized:

- `logging.structured.format.console=com.contentgrid.common.logging.ContentGridStructuredLogFormatter`
- `logging.config=classpath:com/contentgrid/common/logging/logback-spring.xml`
- `spring.main.banner-mode=off`

The packaged Logback configuration writes structured records to stdout only. Properties such as `logging.file.name` do
not add a file appender. It does not replace an existing `logback-test.xml`, `logback-test-spring.xml`, `logback.xml`, or
`logback-spring.xml`. An explicitly empty `logging.structured.format.console` leaves Logback configuration selection to
Boot. When Logback is absent, no Logback-specific defaults are installed.

The `component` field is taken from `spring.application.name`; it is omitted when that property is absent. Application
records contain `timestamp` (numeric Unix seconds with millisecond precision), `type`, `loggerName`, `severity`, `thread`,
`shortMessage`, `fullMessage`, and nested MDC/key-value `context` fields. Source location and caller data are never
collected. `fullMessage` includes the complete throwable, cause and suppressed chain.

#### Access logging (Reactor Netty only)

**Tomcat is not supported by this access-log integration.** Tomcat services such as Appserver can still use the JSON
application logging described above.

The starter does not pull in Reactor Netty. The integration requires Reactor Netty, Boot's Reactor Netty server support,
and ContentGrid logging to be enabled.

Access logging is off by default. Enable each port independently:

| Port | Setting | JSON `server` field |
| --- | --- | --- |
| Main | JVM option `-Dreactor.netty.http.server.accessLogEnabled=true` | `main` |
| Separate Actuator management port | Spring property `contentgrid.logging.access.management.enabled=true` | `management` |

When both share a port, only the main setting applies, including for Actuator requests. With ContentGrid logging active,
the main JVM flag does not enable logging on a separate management port. Setting `contentgrid.logging.enabled=false`
leaves native Netty access logging unchanged.

One `type=access` JSON record is written when the response write completes. It includes `server`, `timestamp` (the log
event time), `component`, `requestTime` (seconds with millisecond precision), `responseStatus`, `requestMethod`,
`requestUri` (the original URI including its query string), `request` (method, URI and protocol), and `remoteAddr`
(client host address without port, or the forwarded address when request forwarding is enabled).

An application can replace the main-port customizer by declaring its own `NettyServerCustomizer` bean named
`accessLogServerCustomizer`. Unrelated `NettyServerCustomizer` beans do not prevent it from being installed.

### Actuator security

Allows some actuator endpoints through spring-security.

1. All endpoints are accessible when accessed from the loopback interface
2. Publicly exposed endpoints (`/actuator/health` & `/actuator/info`) are always made accessible
3. Privately exposed endpoints (`/actuator/metrics` & `/actuator/prometheus`) are made accessible when the management
   server runs on a separate port

### Multi-tenant OAuth2 resource server

Allow configuring multiple trusted JWT issuers that will all be trusted.

The configuration property `contentgrid.security.oauth2.trusted-jwt-issuers` can be set to a list of JWT issuer URIs.

The configuration automatically backs-away when a `SecurityFilterChain` is configured.

This is a multi-value alternative to `spring.security.oauth2.resourceserver.jwt.issuer-uri`.

### Disconnected client handling

The default of spring is to accidentally send a HTTP 200 OK response when a connection reset occurs,
even when the connection reset is due to a dependency that is called by the server (not only when the client resets the
connection).

We patch this to return a proper HTTP 500 instead when we are able to.

### Flyway

When using flyway with PostgreSQL, transactional locking is disabled.

This is to be compatible with `CREATE INDEX CONCURRENTLY` and other non-transactional statements,
that don't work together with transactional locking.