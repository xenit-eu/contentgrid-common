package com.contentgrid.common.spring.autoconfigure.logging;

import com.contentgrid.common.logging.HttpAccessLog;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;
import org.apache.catalina.AccessLog;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Emits a structured access event when Tomcat finishes processing a request. */
final class TomcatHttpAccessLogValve extends ValveBase implements AccessLog {

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpAccessLog.CONTENTGRID_ACCESS_LOGGER);

    private final HttpAccessLog.Server listener;
    private boolean requestAttributesEnabled = true;

    TomcatHttpAccessLogValve(HttpAccessLog.Server listener) {
        super(true);
        this.listener = listener;
    }

    @Override
    public void invoke(Request request, Response response) throws IOException, ServletException {
        // Logging happens in the AccessLog callback, including for asynchronous requests.
        getNext().invoke(request, response);
    }

    @Override
    public void log(@Nullable Request request, @Nullable Response response, long nanos) {
        if (!LOGGER.isInfoEnabled() || request == null || response == null || request.getCoyoteRequest() == null) {
            return;
        }

        var start = request.getCoyoteRequest().getStartInstant();
        String method = request.getMethod();
        String uri = request.getRequestURI();
        String query = request.getQueryString();
        if (uri != null && query != null) {
            uri += "?" + query;
        }
        String protocol = requestAttribute(request, PROTOCOL_ATTRIBUTE, request.getProtocol());
        String requestLine = method != null && uri != null
                ? method + " " + uri + (protocol != null ? " " + protocol : "") : null;
        // RemoteIpValve restores the original request but leaves the resolved client address as an access-log attribute.
        String remoteAddr = requestAttribute(request, REMOTE_ADDR_ATTRIBUTE, request.getRemoteAddr());

        var accessLog = new HttpAccessLog(
                BigDecimal.valueOf(start != null ? start.toEpochMilli() : System.currentTimeMillis(), 3),
                BigDecimal.valueOf(TimeUnit.NANOSECONDS.toMillis(nanos), 3),
                response.getStatus(),
                method != null ? method : "",
                uri != null ? uri : "",
                requestLine,
                remoteAddr,
                this.listener,
                Thread.currentThread().getName()
        );
        // The formatter reads the typed payload rather than the message, just as it does for Netty.
        LOGGER.atInfo().addKeyValue(HttpAccessLog.EVENT_KEY, accessLog).log("Unused");
    }

    private @Nullable String requestAttribute(Request request, String name, @Nullable String fallback) {
        if (this.requestAttributesEnabled && request.getAttribute(name) instanceof String value) {
            return value;
        }
        return fallback;
    }

    @Override
    public void setRequestAttributesEnabled(boolean requestAttributesEnabled) {
        this.requestAttributesEnabled = requestAttributesEnabled;
    }

    @Override
    public boolean getRequestAttributesEnabled() {
        return this.requestAttributesEnabled;
    }
}
