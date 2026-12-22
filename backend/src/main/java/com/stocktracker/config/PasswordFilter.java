package com.stocktracker.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One shared password for the whole app, for a deployment only you use. The browser sends it
 * in the {@code X-App-Key} header, or as {@code ?key=} on the WebSocket URL (browsers can't
 * set headers there). With no password configured (local development) everything is open.
 *
 * <p>After {@link #MAX_FAILURES} wrong guesses from one address within a minute, that address
 * is refused for the rest of the minute, so the password can't be brute-forced quickly.
 */
public class PasswordFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-App-Key";
    static final int MAX_FAILURES = 10;

    private record Failures(long windowStart, int count) {
    }

    private final byte[] password;
    private final Map<String, Failures> failures = new ConcurrentHashMap<>();

    public PasswordFilter(String password) {
        this.password = password == null ? new byte[0] : password.getBytes(StandardCharsets.UTF_8);
    }

    public boolean enabled() {
        return password.length > 0;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // CORS preflights carry no credentials by design.
        return !enabled() || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ip = clientIp(request);
        long minute = Instant.now().getEpochSecond() / 60;
        Failures f = failures.get(ip);
        if (f != null && f.windowStart() == minute && f.count() >= MAX_FAILURES) {
            response.sendError(429, "Too many wrong passwords; wait a minute");
            return;
        }
        String given = request.getHeader(HEADER);
        if (given == null) given = request.getParameter("key");
        if (given != null && MessageDigest.isEqual(password, given.getBytes(StandardCharsets.UTF_8))) {
            chain.doFilter(request, response);
            return;
        }
        failures.merge(ip, new Failures(minute, 1),
                (old, one) -> old.windowStart() == minute ? new Failures(minute, old.count() + 1) : one);
        if (failures.size() > 10_000) failures.clear();
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Password required");
    }

    /** Behind the HTTPS proxy, the real client address is in X-Forwarded-For. */
    private static String clientIp(HttpServletRequest request) {
        String fwd = request.getHeader("X-Forwarded-For");
        return fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : request.getRemoteAddr();
    }
}
