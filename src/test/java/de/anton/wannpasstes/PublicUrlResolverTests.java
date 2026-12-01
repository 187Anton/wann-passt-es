package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Join links follow the address the host used, including reverse-proxy
 * headers (round 4, criterion D1).
 */
class PublicUrlResolverTests {

    private final PublicUrlResolver resolver = new PublicUrlResolver();

    @Test
    void usesRequestAddressWithoutProxy() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/lobby/token");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(8081);

        assertEquals("http://localhost:8081/join/token", resolver.joinUrl(request, "token"));
    }

    @Test
    void omitsDefaultHttpPort() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(80);

        assertEquals("http://localhost/join/token", resolver.joinUrl(request, "token"));
    }

    @Test
    void usesXForwardedHeadersBehindTunnel() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/lobby/token");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(8081);
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Host", "random-words.trycloudflare.com");

        assertEquals("https://random-words.trycloudflare.com/join/token",
                resolver.joinUrl(request, "token"));
    }

    @Test
    void keepsXForwardedPortWhenNotDefault() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(8081);
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Host", "meet.example.org");
        request.addHeader("X-Forwarded-Port", "8443");

        assertEquals("https://meet.example.org:8443/join/token",
                resolver.joinUrl(request, "token"));
    }

    @Test
    void prefersStandardForwardedHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(8081);
        request.addHeader("Forwarded", "for=192.0.2.60;proto=https;host=meet.example.com");
        request.addHeader("X-Forwarded-Proto", "http");
        request.addHeader("X-Forwarded-Host", "wrong.example.org");

        assertEquals("https://meet.example.com/join/token", resolver.joinUrl(request, "token"));
    }

    @Test
    void ignoresInvalidForwardedHost() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(8081);
        request.addHeader("X-Forwarded-Host", "evil.example.org/path");
        request.addHeader("X-Forwarded-Proto", "https");

        assertEquals("https://localhost:8081/join/token", resolver.joinUrl(request, "token"));
    }

    @Test
    void keepsContextPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app/lobby/token");
        request.setContextPath("/app");
        request.setScheme("https");
        request.setServerName("example.org");
        request.setServerPort(443);

        assertEquals("https://example.org/app/join/token", resolver.joinUrl(request, "token"));
    }
}
