package com.javaguy.urlshortener.ratelimit;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientKeyResolverTest {

    private final ClientKeyResolver resolver = resolver("X-Forwarded-For");

    @Test
    void uses_first_hop_of_forwarded_header() {
        var request = request("203.0.113.7, 70.41.3.18, 150.172.238.178");
        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void uses_single_hop_header_value_as_is() {
        var request = request("203.0.113.7");
        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void falls_back_to_remote_address_when_header_is_absent() {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        assertThat(resolver.resolve(request)).isEqualTo("10.1.2.3");
    }

    @Test
    void falls_back_to_remote_address_when_header_is_blank() {
        var request = request("");
        assertThat(resolver.resolve(request)).isEqualTo("127.0.0.1");
    }

    @Test
    void honors_a_custom_header_name() {
        var resolver = resolver("X-Real-IP");
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Real-IP", "198.51.100.4");
        assertThat(resolver.resolve(request)).isEqualTo("198.51.100.4");
    }

    @Test
    void blank_header_name_means_always_remote_address() {
        var resolver = resolver(" ");
        var request = request("203.0.113.7");
        assertThat(resolver.resolve(request)).isEqualTo("127.0.0.1");
    }

    private static ClientKeyResolver resolver(String header) {
        return new ClientKeyResolver(
                new RateLimitProperties(true, header, 10, 10, Duration.ofMinutes(1)));
    }

    private static MockHttpServletRequest request(String forwardedFor) {
        var request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", forwardedFor);
        return request;
    }
}
