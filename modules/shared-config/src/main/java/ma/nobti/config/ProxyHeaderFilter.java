package ma.nobti.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;

/**
 * Takes the client address from {@code X-Forwarded-For}, which Caddy overwrites. Spring prefers the standard
 * {@code Forwarded} header, which Caddy passes on as the client sent it, so clients could pick their address.
 */
class ProxyHeaderFilter extends ForwardedHeaderFilter {

    private static final String FORWARDED = "Forwarded";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        super.doFilterInternal(new WithoutForwarded(request), response, chain);
    }

    private static final class WithoutForwarded extends HttpServletRequestWrapper {

        WithoutForwarded(HttpServletRequest request) {
            super(request);
        }

        @Override
        public String getHeader(String name) {
            return FORWARDED.equalsIgnoreCase(name) ? null : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return FORWARDED.equalsIgnoreCase(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !FORWARDED.equalsIgnoreCase(name)).toList());
        }
    }
}
