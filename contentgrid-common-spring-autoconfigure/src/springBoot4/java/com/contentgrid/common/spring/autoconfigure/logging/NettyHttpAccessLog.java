package com.contentgrid.common.spring.autoconfigure.logging;

import com.contentgrid.common.logging.HttpAccessLog;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.ZonedDateTime;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.netty.http.server.ConnectionInformation;
import reactor.netty.http.server.HttpServer;
import reactor.netty.http.server.logging.AccessLog;
import reactor.netty.http.server.logging.AccessLogArgProvider;

/**
 * Emits a structured {@link HttpAccessLog} snapshot when Reactor Netty calls {@link #log()}.
 */
final class NettyHttpAccessLog extends AccessLog {

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpAccessLog.LOGGER_NAME);

    private final HttpAccessLog httpAccessLog;

    private NettyHttpAccessLog(HttpAccessLog httpAccessLog) {
        super("HTTP access");
        this.httpAccessLog = httpAccessLog;
    }

    static HttpServer configure(HttpServer server, boolean enabled, HttpAccessLog.Server listener) {
        // Override Netty's global default even when disabled.
        return server.accessLog(enabled, args -> new NettyHttpAccessLog(snapshot(args, listener)));
    }

    @Override
    protected void log() {
        // The message argument preserves the plain-text output for other Logback configurations.
        LOGGER.atInfo().addKeyValue(HttpAccessLog.EVENT_KEY, this.httpAccessLog).log("{}", this.httpAccessLog);
    }

    private static HttpAccessLog snapshot(AccessLogArgProvider args, HttpAccessLog.Server listener) {
        return new HttpAccessLog(
                timestamp(args.accessDateTime()),
                BigDecimal.valueOf(args.duration(), 3),
                responseStatus(args.status()),
                text(args.method()),
                text(args.uri()),
                request(args),
                remoteAddr(args.connectionInformation()),
                listener
        );
    }

    private static BigDecimal timestamp(@Nullable ZonedDateTime accessDateTime) {
        long epochMillis = accessDateTime != null
                ? accessDateTime.toInstant().toEpochMilli()
                : System.currentTimeMillis();
        return BigDecimal.valueOf(epochMillis, 3);
    }

    private static int responseStatus(@Nullable CharSequence status) {
        return status != null ? Integer.parseInt(status.toString()) : 0;
    }

    private static String text(@Nullable CharSequence value) {
        return value != null ? value.toString() : "";
    }

    private static @Nullable String request(AccessLogArgProvider args) {
        CharSequence method = args.method();
        CharSequence uri = args.uri();
        if (method == null || uri == null) {
            return null;
        }
        String protocol = args.protocol();
        String request = method + " " + uri;
        return protocol != null ? request + " " + protocol : request;
    }

    private static @Nullable String remoteAddr(@Nullable ConnectionInformation connectionInformation) {
        if (connectionInformation == null) {
            return null;
        }
        SocketAddress remoteAddress = connectionInformation.remoteAddress();
        // Forwarded addresses are resolved by Netty's connection information; the port is not part of remoteAddr.
        return remoteAddress instanceof InetSocketAddress inetSocketAddress
                ? inetSocketAddress.getHostString()
                : null;
    }
}
