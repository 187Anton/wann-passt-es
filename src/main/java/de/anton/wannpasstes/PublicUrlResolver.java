package de.anton.wannpasstes;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds absolute links for the lobby from the address the host used to open
 * the page. Reverse proxies such as cloudflared set {@code Forwarded} or
 * {@code X-Forwarded-*} headers; without a proxy the request's own scheme,
 * host and port are used. There is no configured public base address.
 */
@Component
public class PublicUrlResolver {

    private static final int DEFAULT_HTTP_PORT = 80;
    private static final int DEFAULT_HTTPS_PORT = 443;

    /** Absolute join link for the token, e.g. {@code https://example.org/join/abc}. */
    public String joinUrl(HttpServletRequest request, String token) {
        String contextPath = request.getContextPath() == null ? "" : request.getContextPath();
        return baseUrl(request) + contextPath + "/join/" + token;
    }

    /** Scheme, host and (non-default) port of the current request. */
    String baseUrl(HttpServletRequest request) {
        String scheme = null;
        String host = null;
        String port = null;

        String forwarded = firstHeaderValue(request, "Forwarded");
        if (forwarded != null) {
            Map<String, String> parameters = parseForwarded(forwarded);
            scheme = parameters.get("proto");
            host = parameters.get("host");
        }

        if (host == null) {
            host = firstHeaderValue(request, "X-Forwarded-Host");
            scheme = firstHeaderValue(request, "X-Forwarded-Proto");
            port = firstHeaderValue(request, "X-Forwarded-Port");
        }

        scheme = validScheme(scheme) ? scheme.toLowerCase(Locale.ROOT) : request.getScheme();
        if (!validScheme(scheme)) {
            scheme = "http";
        }

        boolean trustedHost = validHost(host);
        String hostAndPort = trustedHost
                ? host.strip()
                : request.getServerName() + ":" + request.getServerPort();

        String hostName;
        String hostPort = null;
        if (hostAndPort.startsWith("[")) {
            int closing = hostAndPort.indexOf(']');
            hostName = closing < 0 ? hostAndPort : hostAndPort.substring(0, closing + 1);
            if (closing >= 0 && closing + 1 < hostAndPort.length()
                    && hostAndPort.charAt(closing + 1) == ':') {
                hostPort = hostAndPort.substring(closing + 2);
            }
        } else {
            int colon = hostAndPort.indexOf(':');
            if (colon > 0 && colon == hostAndPort.lastIndexOf(':')) {
                hostName = hostAndPort.substring(0, colon);
                hostPort = hostAndPort.substring(colon + 1);
            } else {
                hostName = hostAndPort;
            }
        }

        if (hostPort == null && port != null) {
            hostPort = port;
        }
        if (hostPort == null && !trustedHost) {
            hostPort = String.valueOf(request.getServerPort());
        }

        String normalizedPort = normalizePort(hostPort);
        int defaultPort = "https".equals(scheme) ? DEFAULT_HTTPS_PORT : DEFAULT_HTTP_PORT;
        boolean includePort = normalizedPort != null && Integer.parseInt(normalizedPort) != defaultPort;

        return scheme + "://" + hostName + (includePort ? ":" + normalizedPort : "");
    }

    private static Map<String, String> parseForwarded(String header) {
        String first = header.split(",")[0];
        Map<String, String> parameters = new java.util.LinkedHashMap<>();
        for (String part : first.split(";")) {
            int equals = part.indexOf('=');
            if (equals < 0) {
                continue;
            }
            String name = part.substring(0, equals).strip().toLowerCase(Locale.ROOT);
            String value = part.substring(equals + 1).strip();
            if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
                value = value.substring(1, value.length() - 1);
            }
            parameters.put(name, value);
        }
        return parameters;
    }

    private static String firstHeaderValue(HttpServletRequest request, String name) {
        List<String> values = java.util.Collections.list(request.getHeaders(name));
        if (values.isEmpty()) {
            return null;
        }
        String first = values.getFirst().split(",")[0].strip();
        return first.isEmpty() ? null : first;
    }

    private static boolean validScheme(String scheme) {
        return scheme != null
                && ("http".equalsIgnoreCase(scheme.strip()) || "https".equalsIgnoreCase(scheme.strip()));
    }

    /** Host names must not contain whitespace, path or control characters. */
    private static boolean validHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String stripped = host.strip();
        if (stripped.length() > 255) {
            return false;
        }
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            boolean allowed = Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == ':'
                    || c == '[' || c == ']';
            if (!allowed) {
                return false;
            }
        }
        return !stripped.contains("..");
    }

    private static String normalizePort(String port) {
        if (port == null || port.isBlank()) {
            return null;
        }
        try {
            int value = Integer.parseInt(port.strip());
            return value > 0 && value <= 65535 ? String.valueOf(value) : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
