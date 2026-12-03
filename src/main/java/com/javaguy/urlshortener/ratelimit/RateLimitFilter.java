package com.javaguy.urlshortener.ratelimit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.javaguy.urlshortener.shared.exception.ErrorKind;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Throttles {@code POST /api/short-links} per client via the configured {@link RateLimiter}.
 * Runs ahead of the controller, so an over-limit request never reaches the service layer.
 * Rejections are rendered here (rather than via an exception) because filters execute before
 * the dispatcher servlet: they render {@link ErrorKind#TOO_MANY_REQUESTS} directly as
 * {@code 429} + {@code Retry-After} + a ProblemDetail with machine code {@code RATE_LIMITED}.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final String CREATE_PATH = "/api/short-links";

    private final RateLimiter rateLimiter;
    private final ClientKeyResolver clientKeyResolver;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(RateLimiter rateLimiter,
                           ClientKeyResolver clientKeyResolver,
                           RateLimitProperties properties,
                           ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.clientKeyResolver = clientKeyResolver;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.enabled()) {
            return true;
        }
        // the app has no servlet context path; the URI is the full request path
        return !("POST".equals(request.getMethod()) && CREATE_PATH.equals(request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        var decision = rateLimiter.tryAcquire(clientKeyResolver.resolve(request));
        if (decision.allowed()) {
            filterChain.doFilter(request, response);
            return;
        }
        writeTooManyRequests(response, decision.retryAfter());
    }

    private void writeTooManyRequests(HttpServletResponse response, Duration retryAfter)
            throws IOException {
        var detail = "Rate limit exceeded: at most %d creations per %s for this client"
                .formatted(properties.refillAmount(), properties.refillPeriod());
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, detail);
        problem.setTitle("Too Many Requests");
        problem.setProperty("code", "RATE_LIMITED");

        var retryAfterSeconds = Math.max(1, (retryAfter.toMillis() + 999) / 1000);
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(problem));
    }
}
