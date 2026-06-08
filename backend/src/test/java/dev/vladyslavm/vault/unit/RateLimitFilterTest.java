package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.config.RateLimitFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimitFilterTest {

    @Test
    void login_requests_use_interactive_limit() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 2, 5);

        assertEquals(200, apply(filter, "/auth/login", "198.51.100.10", null).getStatus());
        assertEquals(200, apply(filter, "/auth/login", "198.51.100.10", null).getStatus());

        MockHttpServletResponse blocked = apply(filter, "/auth/login", "198.51.100.10", null);

        assertEquals(429, blocked.getStatus());
        assertTrue(blocked.getContentAsString().contains("Maximum 2 login requests per minute."));
    }

    @Test
    void demo_requests_use_demo_limit_and_do_not_share_login_bucket() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 2);

        assertEquals(200, apply(filter, "/auth/login", "198.51.100.11", null).getStatus());
        assertEquals(200, apply(filter, "/auth/demo/ADMIN", "198.51.100.11", null).getStatus());
        assertEquals(200, apply(filter, "/auth/demo/ADMIN", "198.51.100.11", null).getStatus());

        MockHttpServletResponse blocked = apply(filter, "/auth/demo/ADMIN", "198.51.100.11", null);

        assertEquals(429, blocked.getStatus());
        assertTrue(blocked.getContentAsString().contains("Maximum 2 demo requests per minute."));
    }

    @Test
    void refresh_and_logout_are_not_limited() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 1);

        assertEquals(200, apply(filter, "/auth/refresh", "198.51.100.12", null).getStatus());
        assertEquals(200, apply(filter, "/auth/refresh", "198.51.100.12", null).getStatus());
        assertEquals(200, apply(filter, "/auth/logout", "198.51.100.12", null).getStatus());
    }

    @Test
    void disabled_filter_bypasses_rate_limiting() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(false, 1, 1);

        assertEquals(200, apply(filter, "/auth/login", "198.51.100.13", null).getStatus());
        assertEquals(200, apply(filter, "/auth/login", "198.51.100.13", null).getStatus());
        assertEquals(200, apply(filter, "/auth/demo/ADMIN", "198.51.100.13", null).getStatus());
    }

    @Test
    void forwarded_header_is_ignored_by_bucket_key() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 1);

        assertEquals(200, apply(filter, "/auth/login", "198.51.100.14", "203.0.113.10").getStatus());

        MockHttpServletResponse blocked = apply(filter, "/auth/login", "198.51.100.14", "203.0.113.11");

        assertEquals(429, blocked.getStatus());
    }

    private MockHttpServletResponse apply(
            RateLimitFilter filter,
            String path,
            String remoteAddr,
            String forwardedFor
    ) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
