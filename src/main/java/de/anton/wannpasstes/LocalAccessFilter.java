package de.anton.wannpasstes;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * Keeps the personal pages (planning, comparison, location search, search
 * profiles) on the host's computer when the app is reachable through a tunnel
 * or the local network. Requests from other devices may only use the joint
 * planning ({@code /plans/...}), static resources and error pages.
 * <p>
 * A request counts as local if it comes from a loopback address and carries no
 * proxy headers. After the {@code ForwardedHeaderFilter} (see
 * {@link WebConfiguration}) the remote address of a proxied request is already
 * the client's address from {@code X-Forwarded-For}; the header checks also
 * cover setups without that filter. Can be switched off with
 * {@code app.local-only-pages=false}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class LocalAccessFilter extends OncePerRequestFilter {

    private static final List<String> PUBLIC_PREFIXES = List.of("/plans/", "/css/", "/js/");
    private static final List<String> PUBLIC_PATHS = List.of("/plans", "/favicon.svg", "/error");
    private static final List<String> PROXY_HEADERS = List.of(
            "X-Forwarded-For", "X-Forwarded-Host", "Forwarded", "Cf-Connecting-Ip", "X-Real-Ip");

    private final boolean enabled;

    public LocalAccessFilter(@Value("${app.local-only-pages:true}") boolean enabled) {
        this.enabled = enabled;
    }

    static boolean isPublicPath(String path) {
        return PUBLIC_PATHS.contains(path) || PUBLIC_PREFIXES.stream().anyMatch(path::startsWith);
    }

    static boolean isLocal(HttpServletRequest request) {
        if (PROXY_HEADERS.stream().anyMatch(header -> request.getHeader(header) != null)) {
            return false;
        }
        try {
            String address = request.getRemoteAddr();
            return address != null && InetAddress.getByName(address).isLoopbackAddress();
        } catch (UnknownHostException exception) {
            return false;
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (enabled && !isPublicPath(path) && !isLocal(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        chain.doFilter(request, response);
    }
}
