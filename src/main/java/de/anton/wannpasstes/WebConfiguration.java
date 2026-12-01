package de.anton.wannpasstes;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ForwardedHeaderFilter;

/**
 * Applies {@code Forwarded} and {@code X-Forwarded-Host/-Proto/-Port/-Prefix/-For}
 * headers of a proxy or tunnel (e.g. cloudflared) to the request, so that
 * links built from the current request (join link, QR code) use the address
 * the browser used. Registered in code instead of
 * {@code server.forward-headers-strategy=framework}, so that it is active in
 * every configuration, including tests with their own properties.
 * <p>
 * The headers are trusted from every client. That is acceptable here: they
 * only change links shown in the response to the very request that sent them.
 */
@Configuration
public class WebConfiguration {

    @Bean
    public FilterRegistrationBean<ForwardedHeaderFilter> forwardedHeaderFilter() {
        FilterRegistrationBean<ForwardedHeaderFilter> registration =
                new FilterRegistrationBean<>(new ForwardedHeaderFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
