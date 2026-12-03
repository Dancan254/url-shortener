package com.javaguy.urlshortener.analytics;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.javaguy.urlshortener.BaseIntegrationTest;
import com.javaguy.urlshortener.shared.config.MutableClock;
import com.javaguy.urlshortener.shortlink.ShortLinkRepository;
import com.javaguy.urlshortener.shortlink.ShortLinkService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureRestTestClient
@Import(ClickAnalyticsIntegrationTest.MutableClockConfig.class)
class ClickAnalyticsIntegrationTest extends BaseIntegrationTest {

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
    ClickEventRepository clickEventRepository;

    @Autowired
    ShortLinkRepository shortLinkRepository;

    @Autowired
    ShortLinkService shortLinkService;

    @BeforeEach
    void resetClock() {
        CLOCK.advance(Duration.between(CLOCK.instant(), FIXED_NOW));
    }

    record CreatedLink(String code, String shortUrl, String originalUrl, String createdAt, String expiresAt) {}

    record StatsResponse(String code, Long totalClicks, String lastClickedAt, Long clicksLast7Days) {}

    @Test
    void should_report_zero_clicks_for_a_never_clicked_link() {
        var created = create(LONG_URL);

        client.get().uri("/api/short-links/{code}/stats", created.code())
                .exchange()
                .expectStatus().isOk()
                .expectBody(StatsResponse.class)
                .value(stats -> {
                    assertThat(stats.code()).isEqualTo(created.code());
                    assertThat(stats.totalClicks()).isZero();
                    assertThat(stats.lastClickedAt()).isNull();
                    assertThat(stats.clicksLast7Days()).isZero();
                });
    }

    @Test
    void should_record_redirects_and_report_total_and_last_click() {
        var created = create(LONG_URL);

        redirect(created.code(), "https://referrer.example/page", "Mozilla/5.0 (integration test)");
        redirect(created.code(), null, null);

        client.get().uri("/api/short-links/{code}/stats", created.code())
                .exchange()
                .expectStatus().isOk()
                .expectBody(StatsResponse.class)
                .value(stats -> {
                    assertThat(stats.totalClicks()).isEqualTo(2);
                    assertThat(stats.lastClickedAt()).isEqualTo(FIXED_NOW.toString());
                    assertThat(stats.clicksLast7Days()).isEqualTo(2);
                });
    }

    @Test
    void should_capture_referrer_and_user_agent_when_present_and_nulls_otherwise() {
        var created = create(LONG_URL);

        redirect(created.code(), "https://referrer.example/page", "Mozilla/5.0 (integration test)");
        redirect(created.code(), null, null);

        var linkId = shortLinkRepository.findByCode(created.code()).orElseThrow().getId();
        var events = clickEventRepository.findAll().stream()
                .filter(event -> event.getShortLinkId().equals(linkId))
                .toList();
        assertThat(events).hasSize(2);

        var withMetadata = events.stream()
                .filter(event -> event.getReferrer() != null)
                .findFirst().orElseThrow();
        assertThat(withMetadata.getReferrer()).isEqualTo("https://referrer.example/page");
        assertThat(withMetadata.getUserAgent()).isEqualTo("Mozilla/5.0 (integration test)");
        assertThat(events.stream().filter(event -> event.getReferrer() == null)).hasSize(1);
    }

    @Test
    void should_count_only_clicks_within_the_rolling_7_day_window() {
        var created = create(LONG_URL);

        redirect(created.code(), null, null);                    // T0 — outside the window later
        CLOCK.advance(Duration.ofDays(7));                       // exactly now - 7 days → counted
        redirect(created.code(), null, null);
        CLOCK.advance(Duration.ofSeconds(1));
        redirect(created.code(), null, null);

        client.get().uri("/api/short-links/{code}/stats", created.code())
                .exchange()
                .expectStatus().isOk()
                .expectBody(StatsResponse.class)
                .value(stats -> {
                    assertThat(stats.totalClicks()).isEqualTo(3);
                    assertThat(stats.clicksLast7Days()).isEqualTo(2);
                    assertThat(stats.lastClickedAt()).isEqualTo(FIXED_NOW.plus(Duration.ofDays(7)).plusSeconds(1).toString());
                });
    }

    @Test
    void clicks_exactly_at_the_7_day_boundary_are_counted() {
        var created = create(LONG_URL);

        redirect(created.code(), null, null);      // at FIXED_NOW
        CLOCK.advance(Duration.ofDays(7));         // the click is now exactly now - 7 days

        client.get().uri("/api/short-links/{code}/stats", created.code())
                .exchange()
                .expectStatus().isOk()
                .expectBody(StatsResponse.class)
                .value(stats -> assertThat(stats.clicksLast7Days()).isEqualTo(1));
    }

    @Test
    void purge_should_delete_expired_links_even_when_they_have_click_events() {
        var expiring = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":60}");
        redirect(expiring.code(), null, null);
        var surviving = create(LONG_URL);
        redirect(surviving.code(), null, null);

        var expiringLinkId = shortLinkRepository.findByCode(expiring.code()).orElseThrow().getId();
        var survivingLinkId = shortLinkRepository.findByCode(surviving.code()).orElseThrow().getId();
        assertThat(eventsFor(expiringLinkId)).hasSize(1);

        CLOCK.advance(Duration.ofSeconds(120));
        var removed = shortLinkService.purgeExpired();

        assertThat(removed).isEqualTo(1);
        assertThat(shortLinkRepository.findByCode(expiring.code())).isEmpty();
        assertThat(eventsFor(expiringLinkId)).isEmpty();
        assertThat(shortLinkRepository.findByCode(surviving.code())).isPresent();
        assertThat(eventsFor(survivingLinkId)).hasSize(1);
    }

    @Test
    void should_return_404_problem_detail_for_unknown_code() {
        client.get().uri("/api/short-links/{code}/stats", "does-not-exist")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.title").isEqualTo("Resource Not Found")
                .jsonPath("$.detail").isEqualTo("ShortLink not found: does-not-exist");
    }

    @Test
    void should_not_record_clicks_for_unknown_codes() {
        var before = clickEventRepository.count();

        client.get().uri("/r/does-not-exist")
                .exchange()
                .expectStatus().isNotFound();

        assertThat(clickEventRepository.count()).isEqualTo(before);
    }

    @Test
    void should_not_record_clicks_for_expired_links() {
        var created = createWithBody("{\"url\":\"" + LONG_URL + "\",\"ttl\":60}");
        CLOCK.advance(Duration.ofSeconds(120));

        client.get().uri("/r/{code}", created.code())
                .exchange()
                .expectStatus().isEqualTo(410);

        client.get().uri("/api/short-links/{code}/stats", created.code())
                .exchange()
                .expectStatus().isOk()
                .expectBody(StatsResponse.class)
                .value(stats -> assertThat(stats.totalClicks()).isZero());
    }

    private List<ClickEvent> eventsFor(Long linkId) {
        return clickEventRepository.findAll().stream()
                .filter(event -> event.getShortLinkId().equals(linkId))
                .toList();
    }

    private void redirect(String code, String referrer, String userAgent) {
        var request = client.get().uri("/r/{code}", code);
        if (referrer != null) {
            request = request.header(HttpHeaders.REFERER, referrer);
        }
        if (userAgent != null) {
            request = request.header(HttpHeaders.USER_AGENT, userAgent);
        }
        request.exchange()
                .expectStatus().isFound()
                .expectHeader().valueEquals("Location", LONG_URL);
    }

    private CreatedLink create(String url) {
        return createWithBody("{\"url\":\"" + url + "\"}");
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
