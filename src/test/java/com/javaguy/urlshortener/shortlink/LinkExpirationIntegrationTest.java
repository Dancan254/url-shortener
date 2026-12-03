package com.javaguy.urlshortener.shortlink;

import java.time.Duration;
import java.time.Instant;

import com.javaguy.urlshortener.BaseIntegrationTest;
import com.javaguy.urlshortener.shared.config.MutableClock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureRestTestClient
@Import(LinkExpirationIntegrationTest.MutableClockConfig.class)
class LinkExpirationIntegrationTest extends BaseIntegrationTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final MutableClock CLOCK = new MutableClock(FIXED_NOW);

    private static final String LONG_URL = "https://example.com/some/very/long/path?with=query";

    @TestConfiguration(proxyBeanMethods = false)
    static class MutableClockConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return CLOCK;
        }
    }

    @Autowired
    RestTestClient client;

    @Autowired
    ShortLinkRepository repository;

    @Autowired
    ShortLinkService service;

    @BeforeEach
    void resetClock() {
        CLOCK.advance(Duration.between(CLOCK.instant(), FIXED_NOW));
    }

    record CreatedLink(String code, String shortUrl, String originalUrl, String createdAt, String expiresAt) {}

    @Test
    void should_create_link_with_expires_at_when_ttl_is_given() {
        var created = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":3600}");

        assertThat(Instant.parse(created.expiresAt())).isEqualTo(FIXED_NOW.plusSeconds(3600));

        var stored = repository.findByCode(created.code());
        assertThat(stored).isPresent();
        assertThat(stored.get().getExpiresAt()).isEqualTo(FIXED_NOW.plusSeconds(3600));
    }

    @Test
    void should_create_link_without_expires_at_when_ttl_is_omitted() {
        var created = createWithBody("{\"url\":\"" + LONG_URL + "\"}");

        assertThat(created.expiresAt()).isNull();
    }

    @Test
    void should_redirect_before_expiry() {
        var created = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":3600}");

        CLOCK.advance(Duration.ofSeconds(3599));

        client.get().uri("/r/{code}", created.code())
                .exchange()
                .expectStatus().isFound()
                .expectHeader().valueEquals("Location", LONG_URL);
    }

    @Test
    void should_return_410_gone_after_expiry() {
        var created = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":3600}");

        CLOCK.advance(Duration.ofSeconds(3600));

        client.get().uri("/r/{code}", created.code())
                .exchange()
                .expectStatus().isEqualTo(410)
                .expectBody()
                .jsonPath("$.status").isEqualTo(410)
                .jsonPath("$.title").isEqualTo("Link Expired")
                .jsonPath("$.detail").isEqualTo("Short link has expired: " + created.code())
                .jsonPath("$.code").isEqualTo("LINK_EXPIRED");
    }

    @Test
    void should_return_302_for_link_without_ttl_ages_later() {
        var created = createWithBody("{\"url\":\"" + LONG_URL + "\"}");

        CLOCK.advance(Duration.ofDays(365 * 10));

        client.get().uri("/r/{code}", created.code())
                .exchange()
                .expectStatus().isFound()
                .expectHeader().valueEquals("Location", LONG_URL);
    }

    @Test
    void should_return_404_not_found_for_unknown_code_regardless_of_time() {
        CLOCK.advance(Duration.ofDays(365 * 10));

        client.get().uri("/r/does-not-exist")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.title").isEqualTo("Resource Not Found");
    }

    @Test
    void should_return_400_problem_detail_when_ttl_is_zero() {
        assertInvalidTtl(0, "ttl: ttl must be a positive number of seconds");
    }

    @Test
    void should_return_400_problem_detail_when_ttl_is_negative() {
        assertInvalidTtl(-5, "ttl: ttl must be a positive number of seconds");
    }

    @Test
    void should_return_400_problem_detail_when_ttl_exceeds_one_year_cap() {
        assertInvalidTtl(31_536_001, "ttl: ttl must be at most 31536000 seconds (365 days)");
    }

    @Test
    void purge_should_hard_delete_expired_links_and_keep_the_rest() {
        var expired = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":60}");
        var active = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":3600}");
        var permanent = createWithBody("{\"url\":\"" + LONG_URL + "\"}");

        CLOCK.advance(Duration.ofSeconds(120));
        var removed = service.purgeExpired();

        assertThat(removed).isEqualTo(1);
        assertThat(repository.findByCode(expired.code())).isEmpty();
        assertThat(repository.findByCode(active.code())).isPresent();
        assertThat(repository.findByCode(permanent.code())).isPresent();
    }

    private void assertInvalidTtl(long ttl, String expectedError) {
        client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"" + LONG_URL + "\",\"ttl\":" + ttl + "}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.title").isEqualTo("Invalid Request")
                .jsonPath("$.detail").isEqualTo("Validation failed")
                .jsonPath("$.errors[0]").isEqualTo(expectedError);
    }

    private CreatedLink createWithBody(String json) {
        var body = client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body(json)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(CreatedLink.class)
                .returnResult()
                .getResponseBody();
        assertThat(body).isNotNull();
        return body;
    }
}
