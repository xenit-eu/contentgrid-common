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

The Boot 4 starter writes one JSON record per line to stdout by default when using Logback. No extra dependency is
needed. Existing Logback configuration and explicit logging settings take precedence. Set
`contentgrid.logging.enabled=false` to opt out. Boot 3 is unchanged.

#### Access logging (Reactor Netty only)

Structured access logs are off by default and are not supported on Tomcat. Enable each Reactor Netty port separately:

- **Main:** `contentgrid.logging.access.main.enabled=true`
- **Separate Actuator management port:** `contentgrid.logging.access.management.enabled=true`

These properties override Netty's JVM access-log flag while ContentGrid logging is enabled. Each completed response
produces one access event on an enabled port. If both listeners share a port, only the main setting applies.

ContentGrid's packaged Logback configuration formats these events as JSON. If you supply your own logging configuration,
route `contentgrid.http.server.AccessLog` to `ContentGridStructuredLogFormatter`, or leave both switches off.
Set `contentgrid.logging.enabled=false` to disable the ContentGrid integration and leave native Netty logging untouched.

#### JSON fields

| Field | Records | Description |
| --- | --- | --- |
| `timestamp` | Both | Log event time as Unix seconds, with millisecond precision. |
| `type` | Both | `application` or `access`. |
| `component` | Both | `spring.application.name`, if set. |
| `loggerName` | Application | Logger name. |
| `severity` | Application | Log level: "TRACE", "DEBUG", "INFO", "WARN", "ERROR" or "FATAL"|
| `thread` | Application | Thread name. |
| `shortMessage` | Application | Formatted message without the stack trace. |
| `fullMessage` | Application | Formatted message, including any exception, causes, and suppressed exceptions. |
| `context` | Application | Nested key-value context, such as trace IDs, when present. |
| `server` | Access | `main` or `management`, identifying the listener. |
| `requestTime` | Access | Request duration in seconds, with millisecond precision. |
| `responseStatus` | Access | HTTP status code as an integer. |
| `requestMethod` | Access | HTTP method. |
| `requestUri` | Access | Original request URI, including the query string. |
| `request` | Access | Request line (method, URI, and protocol), when available. |
| `remoteAddr` | Access | Client address without port, using the forwarded address if enabled. Omitted if unavailable. |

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