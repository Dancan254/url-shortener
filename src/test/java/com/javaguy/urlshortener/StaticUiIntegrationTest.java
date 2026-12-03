package com.javaguy.urlshortener;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureRestTestClient
class StaticUiIntegrationTest extends BaseIntegrationTest {

    @Autowired
    RestTestClient client;

    @Test
    void should_serve_static_index_at_root() {
        var body = client.get().uri("/")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_HTML)
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(body).isNotNull();
        assertThat(body).contains("id=\"shorten-form\"");
        assertThat(body).contains("id=\"url-input\"");
        assertThat(body).contains("id=\"ttl-input\"");
        assertThat(body).contains("styles.css", "app.js");
    }

    @Test
    void should_serve_stats_form_in_index() {
        var body = client.get().uri("/")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(body).isNotNull();
        assertThat(body).contains("id=\"stats-form\"");
        assertThat(body).contains("id=\"stats-code-input\"");
        assertThat(body).contains("id=\"stats-result\"");
    }

    @Test
    void static_assets_must_force_revalidation_so_deploys_are_visible() {
        // regression: jar timestamps are fixed at 1980, so without explicit
        // cache headers browsers heuristically cache styles.css/app.js for
        // ages and users keep seeing pre-deploy assets
        client.get().uri("/styles.css")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().value("Cache-Control", cc -> assertThat(cc).contains("no-cache"));

        client.get().uri("/app.js")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().value("Cache-Control", cc -> assertThat(cc).contains("no-cache"));
    }
}
