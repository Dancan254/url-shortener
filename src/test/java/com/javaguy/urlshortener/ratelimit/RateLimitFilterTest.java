package com.javaguy.urlshortener.ratelimit;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .build();

    @Test
    void passes_request_through_when_limit_allows_it() throws Exception {
        var filter = filter(key -> RateLimiter.Decision.permit(), true);
        var request = new MockHttpServletRequest("POST", "/api/short-links");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void rejects_with_429_retry_after_and_problem_detail_when_limit_is_exceeded() throws Exception {
        var filter = filter(key -> RateLimiter.Decision.deny(Duration.ofSeconds(42)), true);
        var request = new MockHttpServletRequest("POST", "/api/short-links");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest())
                .as("the request must not continue down the chain").isNull();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("42");
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");

        var body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.get("status").asInt()).isEqualTo(429);
        assertThat(body.get("title").asText()).isEqualTo("Too Many Requests");
        assertThat(body.get("code").asText()).isEqualTo("RATE_LIMITED");
        assertThat(body.get("detail").asText()).contains("Rate limit exceeded");
    }

    @Test
    void retry_after_is_rounded_up_to_whole_seconds_with_a_minimum_of_one() throws Exception {
        var filter = filter(key -> RateLimiter.Decision.deny(Duration.ofMillis(10)), true);
        var response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("POST", "/api/short-links"), response,
                new MockFilterChain());

        assertThat(response.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
    }

    @Test
    void does_not_apply_to_other_paths_or_methods() throws Exception {
        var filter = filter(key -> RateLimiter.Decision.deny(Duration.ofMinutes(1)), true);

        var getOnCreatePath = new MockHttpServletRequest("GET", "/api/short-links");
        var chain = new MockFilterChain();
        filter.doFilter(getOnCreatePath, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isSameAs(getOnCreatePath);

        var postOnRedirectPath = new MockHttpServletRequest("POST", "/r/aB3xK9m");
        chain = new MockFilterChain();
        filter.doFilter(postOnRedirectPath, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isSameAs(postOnRedirectPath);
    }

    @Test
    void passes_everything_through_when_disabled() throws Exception {
        var filter = filter(key -> RateLimiter.Decision.deny(Duration.ofMinutes(1)), false);
        var request = new MockHttpServletRequest("POST", "/api/short-links");
        var chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isSameAs(request);
    }

    private RateLimitFilter filter(RateLimiter rateLimiter, boolean enabled) {
        var properties = new RateLimitProperties(enabled, "X-Forwarded-For", 10, 10,
                Duration.ofMinutes(1));
        return new RateLimitFilter(rateLimiter, new ClientKeyResolver(properties), properties,
                objectMapper);
    }
}
