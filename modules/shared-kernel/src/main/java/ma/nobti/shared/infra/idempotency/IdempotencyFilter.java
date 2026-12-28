package ma.nobti.shared.infra.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import ma.nobti.shared.domain.exception.ErrorResponse;
import ma.nobti.shared.infra.CurrentCaller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import org.springframework.web.util.UrlPathHelper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;

/**
 * A client may repeat a request with the same {@code Idempotency-Key}: it runs once, and later copies get
 * the first answer. Only the same user repeating the same request gets it. Failed requests may run again.
 *
 * <p>Runs after Spring Security, which has a lower order, because it needs the user.
 */
@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class IdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);

    private static final String KEY_HEADER = "Idempotency-Key";
    private static final Set<String> METHODS = Set.of("POST", "PUT", "PATCH");
    /** The body is held in memory. No JSON request of the API comes close to this. */
    static final int MAX_BODY_BYTES = 1024 * 1024;

    private final RedisIdempotencyStore store;
    private final ObjectMapper objectMapper;

    public IdempotencyFilter(RedisIdempotencyStore store, ObjectMapper objectMapper) {
        this.store = store;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String key = request.getHeader(KEY_HEADER);
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        return key == null || key.isBlank()
                || !METHODS.contains(request.getMethod())
                // Answers with tokens must not be stored.
                || !path.startsWith("/api/v1/") || path.startsWith("/api/v1/auth/")
                || !isJsonOrEmpty(request.getContentType());
    }

    /** Uploads and forms are left alone: reading their body here would hide it from the controller. */
    private static boolean isJsonOrEmpty(String contentType) {
        return contentType == null || contentType.toLowerCase(java.util.Locale.ROOT)
                .startsWith(MediaType.APPLICATION_JSON_VALUE);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<String> caller = CurrentCaller.id();
        if (caller.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            reject(request, response, HttpStatus.PAYLOAD_TOO_LARGE, "REQUEST_TOO_LARGE", "The request is too large.");
            return;
        }

        String key = fingerprint(caller.get(), request, body);
        boolean reserved;
        Optional<RedisIdempotencyStore.CachedResponse> cached;
        try {
            reserved = store.reserve(key);
            cached = reserved ? Optional.empty() : store.find(key);
        } catch (DataAccessException e) {
            // The client relies on the request not running twice, which cannot be promised now.
            response.setHeader(HttpHeaders.RETRY_AFTER, "10");
            reject(request, response, HttpStatus.SERVICE_UNAVAILABLE, "TRY_AGAIN_LATER",
                    "The request was not processed. Please try again.");
            return;
        }
        if (cached.isPresent()) {
            replay(cached.get(), response);
            return;
        }
        if (!reserved) {
            response.setHeader(HttpHeaders.RETRY_AFTER, "1");
            reject(request, response, HttpStatus.CONFLICT, "REQUEST_IN_PROGRESS",
                    "The same request is still being processed.");
            return;
        }

        var buffered = new ContentCachingResponseWrapper(response);
        boolean finished = false;
        try {
            chain.doFilter(new BufferedBodyRequest(request, body), buffered);
            finished = !request.isAsyncStarted() && HttpStatus.valueOf(buffered.getStatus()).is2xxSuccessful();
        } finally {
            remember(key, buffered, finished);
            buffered.copyBodyToResponse();
        }
    }

    /** The work is done at this point, so a Redis problem must not turn the answer into an error. */
    private void remember(String key, ContentCachingResponseWrapper response, boolean finished) {
        try {
            if (finished) {
                store.save(key, new RedisIdempotencyStore.CachedResponse(response.getStatus(),
                        response.getContentType(), response.getHeader(HttpHeaders.LOCATION),
                        response.getContentAsByteArray()));
            } else {
                store.release(key);
            }
        } catch (RuntimeException e) {
            log.warn("Could not store the outcome of an idempotent request: {}", e.getMessage());
        }
    }

    private static void replay(RedisIdempotencyStore.CachedResponse cached, HttpServletResponse response)
            throws IOException {
        response.setStatus(cached.statusCode());
        if (cached.contentType() != null) {
            response.setContentType(cached.contentType());
        }
        if (cached.location() != null) {
            response.setHeader(HttpHeaders.LOCATION, cached.location());
        }
        response.setHeader("X-Idempotency-Cached", "true");
        response.getOutputStream().write(cached.body());
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                        String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.of(code, message, request.getRequestURI()));
    }

    private static String fingerprint(String caller, HttpServletRequest request, byte[] body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String part : new String[]{caller, request.getMethod(), request.getRequestURI(),
                    String.valueOf(request.getQueryString()), request.getHeader(KEY_HEADER)}) {
                digest.update(part.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest(body));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Hands the body that was already read to the controller. */
    private static final class BufferedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        BufferedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            var in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return in.read();
                }

                @Override
                public int read(byte[] target, int offset, int length) {
                    return in.read(target, offset, length);
                }

                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
