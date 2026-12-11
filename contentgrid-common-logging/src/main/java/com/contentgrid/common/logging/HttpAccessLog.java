package com.contentgrid.common.logging;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Immutable snapshot of a completed HTTP request for access logging.
 * <p>
 * The record only uses Java types so it can be loaded without Reactor Netty. Its timestamp is the request arrival
 * time in Unix seconds; the formatter uses the log event's time for the JSON timestamp.
 * The optional thread name identifies the thread that emitted the event.
 */
public record HttpAccessLog(
        BigDecimal timestamp,
        BigDecimal requestTime,
        int responseStatus,
        String requestMethod,
        String requestUri,
        @Nullable String request,
        @Nullable String remoteAddr,
        Server server,
        @Nullable String thread
) {
    /** Logger used for ContentGrid structured access events. */
    public static final String CONTENTGRID_ACCESS_LOGGER = "contentgrid.http.server.AccessLog";

    /** SLF4J key for an access event carrying this snapshot. */
    public static final String EVENT_KEY = "contentgrid.access";

    public HttpAccessLog(BigDecimal timestamp, BigDecimal requestTime, int responseStatus, String requestMethod,
            String requestUri, @Nullable String request, @Nullable String remoteAddr) {
        this(timestamp, requestTime, responseStatus, requestMethod, requestUri, request, remoteAddr, Server.MAIN);
    }

    public HttpAccessLog(BigDecimal timestamp, BigDecimal requestTime, int responseStatus, String requestMethod,
            String requestUri, @Nullable String request, @Nullable String remoteAddr, Server server) {
        this(timestamp, requestTime, responseStatus, requestMethod, requestUri, request, remoteAddr, server, null);
    }

    public enum Server {
        MAIN, MANAGEMENT
    }
}
