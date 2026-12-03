package com.javaguy.urlshortener.shortlink;

import com.javaguy.urlshortener.BaseIntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureRestTestClient
class ShortLinkApiIntegrationTest extends BaseIntegrationTest {

    private static final String LONG_URL = "https://example.com/very/long/path?with=query&more=params";

    @Autowired
    RestTestClient client;

    record CreatedLink(String code, String shortUrl, String originalUrl, String createdAt) {}

    @Test
    void should_return_201_with_response_shape_when_request_is_valid() {
        var result = client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"" + LONG_URL + "\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(CreatedLink.class)
                .returnResult();

        var body = result.getResponseBody();
        assertThat(body).isNotNull();
        assertThat(body.code()).matches("[0-9A-Za-z]{7}");
        assertThat(body.shortUrl()).endsWith("/r/" + body.code());
        assertThat(result.getResponseHeaders().getLocation()).hasToString(body.shortUrl());
        assertThat(body.originalUrl()).isEqualTo(LONG_URL);
        assertThat(body.createdAt()).isNotBlank();
    }

    @Test
    void should_build_absolute_short_url_from_forwarded_headers() {
        // behind a proxy/tunnel (e.g. cloudflared) the app sees plain http on
        // localhost; server.forward-headers-strategy=framework makes Spring honor
        // X-Forwarded-* so generated short URLs are https like the public entrypoint
        var result = client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "link.example.com")
                .body("{\"url\":\"" + LONG_URL + "\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(CreatedLink.class)
                .returnResult();

        var body = result.getResponseBody();
        assertThat(body).isNotNull();
        assertThat(body.shortUrl()).startsWith("https://link.example.com/r/");
    }

    @Test
    void should_return_400_problem_detail_when_url_is_malformed() {
        assertBadUrl("not-a-url");
    }

    @Test
    void should_return_400_problem_detail_when_url_has_unsupported_scheme() {
        assertBadUrl("ftp://example.com/some/file");
    }

    @Test
    void should_return_400_problem_detail_when_url_is_blank() {
        client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.title").isEqualTo("Invalid Request")
                .jsonPath("$.detail").isEqualTo("Validation failed")
                .jsonPath("$.errors[0]").isEqualTo("url: url is required");
    }

    @Test
    void should_return_400_problem_detail_when_url_exceeds_max_length() {
        var tooLong = "https://example.com/" + "a".repeat(2100);

        client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"" + tooLong + "\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.title").isEqualTo("Invalid Request")
                .jsonPath("$.errors[0]").isEqualTo("url: url must be at most 2048 characters");
    }

    @Test
    void should_create_a_new_code_each_time_the_same_url_is_submitted() {
        var first = create(LONG_URL);
        var second = create(LONG_URL);

        assertThat(first.originalUrl()).isEqualTo(second.originalUrl());
        assertThat(first.code()).isNotEqualTo(second.code());
        assertThat(first.shortUrl()).isNotEqualTo(second.shortUrl());
    }

    @Test
    void should_redirect_to_original_url_when_code_exists() {
        var created = create(LONG_URL);

        client.get().uri("/r/{code}", created.code())
                .exchange()
                .expectStatus().isFound()
                .expectHeader().valueEquals("Location", LONG_URL);
    }

    @Test
    void should_return_404_problem_detail_when_code_is_unknown() {
        client.get().uri("/r/does-not-exist")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.title").isEqualTo("Resource Not Found")
                .jsonPath("$.detail").isEqualTo("ShortLink not found: does-not-exist");
    }

    private void assertBadUrl(String url) {
        client.post().uri("/api/short-links")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"url\":\"" + url + "\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.title").isEqualTo("Invalid Request")
                .jsonPath("$.detail").isEqualTo("Validation failed")
                .jsonPath("$.errors[0]").isEqualTo("url: must be a valid http(s) URL");
    }

    private CreatedLink create(String url) {
        var body = client.post().uri("/api/short-links")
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
