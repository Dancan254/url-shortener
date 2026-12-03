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
}
