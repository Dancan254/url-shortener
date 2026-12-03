package com.javaguy.urlshortener.ratelimit;

import com.javaguy.urlshortener.BaseIntegrationTest;
import com.javaguy.urlshortener.IntegrationTestContainers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rate limiting against a real server with a tight limit (2 creations/minute per key) and a
 * private application context. Each test uses its own client key so buckets never interfere.
 */
@AutoConfigureRestTestClient
@Import(IntegrationTestContainers.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "management.otlp.metrics.export.enabled=false",
        "management.tracing.export.enabled=false",
        "management.logging.export.otlp.enabled=false",
        "app.rate-limit.enabled=true",
        "app.rate-limit.capacity=2",
        "app.rate-limit.refill-amount=2",
        "app.rate-limit.refill-period=PT1M"
    })
class RateLimitApiIntegrationTest extends BaseIntegrationTest {

    @Autowired
    RestTestClient client;

    @Autowired
    ObjectMapper objectMapper;

    record CreatedLink(String code, String shortUrl, String originalUrl, String createdAt) {}

    @Test
    void allows_requests_up_to_the_limit_then_429_with_retry_after() {
        var key = "192.0.2.11";
        createWithForwardedFor(key, "https://example.com/one");
        createWithForwardedFor(key, "https://example.com/two");

        var result = client.post().uri("/api/short-links")
                .header("X-Forwarded-For", key)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"https://example.com/three\"}")
                .exchange()
                .expectStatus().isEqualTo(429)
                .returnResult(String.class);

        var retryAfter = Long.parseLong(result.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER));
        assertThat(retryAfter)
                .as("Retry-After is the seconds until the next token (1 token per 30s)")
                .isBetween(1L, 30L);
        assertThat(result.getResponseHeaders().getContentType().toString())
                .startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

        var body = objectMapper.readTree(result.getResponseBody());
        assertThat(body.get("status").asInt()).isEqualTo(429);
        assertThat(body.get("title").asText()).isEqualTo("Too Many Requests");
        assertThat(body.get("code").asText()).isEqualTo("RATE_LIMITED");
        assertThat(body.get("detail").asText()).contains("Rate limit exceeded");
    }

    @Test
    void a_fresh_client_key_stays_within_the_normal_flow() {
        var created = createWithForwardedFor("192.0.2.12", "https://example.com/fresh");

        assertThat(created.code()).matches("[0-9A-Za-z]{7}");
        assertThat(created.shortUrl()).endsWith("/r/" + created.code());
        assertThat(created.originalUrl()).isEqualTo("https://example.com/fresh");
    }

    @Test
    void remote_address_is_the_key_when_no_forwarded_header_is_present() {
        // no X-Forwarded-For → the key is the test client's remote address (127.0.0.1)
        createWithoutForwardedFor("https://example.com/direct-one");
        createWithoutForwardedFor("https://example.com/direct-two");

        client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"https://example.com/direct-three\"}")
                .exchange()
                .expectStatus().isEqualTo(429);

        // a forwarded client is a different key — unaffected by the remote-address bucket
        createWithForwardedFor("192.0.2.13", "https://example.com/forwarded");
    }

    @Test
    void redirect_endpoint_is_not_rate_limited() {
        var created = createWithForwardedFor("192.0.2.14", "https://example.com/redirect-me");

        for (int i = 0; i < 4; i++) {
            client.get().uri("/r/{code}", created.code())
                    .exchange()
                    .expectStatus().isFound()
                    .expectHeader().valueEquals("Location", "https://example.com/redirect-me");
        }
    }

    private CreatedLink createWithForwardedFor(String forwardedFor, String url) {
        var request = client.post().uri("/api/short-links")
                .header("X-Forwarded-For", forwardedFor);
        return create(request, url);
    }

    private CreatedLink createWithoutForwardedFor(String url) {
        return create(client.post().uri("/api/short-links"), url);
    }

    private CreatedLink create(RestTestClient.RequestBodySpec request, String url) {
        var body = request
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"" + url + "\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(CreatedLink.class)
                .returnResult()
                .getResponseBody();
        assertThat(body).isNotNull();
        return body;
    }
}
