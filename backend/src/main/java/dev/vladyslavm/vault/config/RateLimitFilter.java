package dev.vladyslavm.vault.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.Refill;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MAX_BUCKETS = 20_000;

    private final boolean enabled;
    private final int loginRequestsPerMinute;
    private final int demoRequestsPerMinute;
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(MAX_BUCKETS)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();

    public RateLimitFilter(
            @org.springframework.beans.factory.annotation.Value("${vault.rate-limit.enabled:true}") boolean enabled,
            @org.springframework.beans.factory.annotation.Value("${vault.rate-limit.login-requests-per-minute:20}") int loginRequestsPerMinute,
            @org.springframework.beans.factory.annotation.Value("${vault.rate-limit.demo-requests-per-minute:60}") int demoRequestsPerMinute
    ) {
        this.enabled = enabled;
        this.loginRequestsPerMinute = loginRequestsPerMinute;
        this.demoRequestsPerMinute = demoRequestsPerMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!enabled || !"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String path = request.getServletPath();
        return !path.equals("/auth/login")
                && !path.startsWith("/auth/demo/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        RateLimitScope scope = resolveScope(request.getServletPath());
        String bucketKey = scope.name() + ":" + request.getRemoteAddr();
        Bucket bucket = buckets.get(bucketKey, ignored -> newBucket(scope));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        if (probe.isConsumed()) {
            filterChain.doFilter(request, response);
        } else {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("""
                    {"type":"https://vault.vladyslavm.dev/errors/rate-limit",\
                    "title":"Too Many Requests",\
                    "status":429,\
                    "detail":"Rate limit exceeded. Maximum %d %s requests per minute."}"""
                    .formatted(scope.limit(this), scope.label));
        }
    }

    private Bucket newBucket(RateLimitScope scope) {
        int limit = scope.limit(this);
        Bandwidth bandwidth = Bandwidth.classic(limit, Refill.greedy(limit, WINDOW));
        return Bucket.builder()
                .addLimit(bandwidth)
                .build();
    }

    private RateLimitScope resolveScope(String path) {
        if ("/auth/login".equals(path)) {
            return RateLimitScope.LOGIN;
        }
        return RateLimitScope.DEMO;
    }

    private enum RateLimitScope {
        LOGIN("login") {
            @Override
            int limit(RateLimitFilter filter) {
                return filter.loginRequestsPerMinute;
            }
        },
        DEMO("demo") {
            @Override
            int limit(RateLimitFilter filter) {
                return filter.demoRequestsPerMinute;
            }
        };

        private final String label;

        RateLimitScope(String label) {
            this.label = label;
        }

        abstract int limit(RateLimitFilter filter);
    }
}
