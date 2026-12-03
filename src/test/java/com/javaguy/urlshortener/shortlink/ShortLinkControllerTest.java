package com.javaguy.urlshortener.shortlink;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import com.javaguy.urlshortener.analytics.ClickEventRecorder;
import com.javaguy.urlshortener.analytics.ClickEventRepository;
import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShortLinkControllerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final ShortLinkService service = mock(ShortLinkService.class);
    private final ClickEventRecorder recorder = mock(ClickEventRecorder.class);
    private final ShortLinkController controller = new ShortLinkController(service, recorder);

    @Test
    void should_record_click_with_referrer_and_user_agent_and_redirect() {
        var link = persistedLink("aaaaaaa", 7L, "https://example.com/target");
        when(service.findByCode("aaaaaaa")).thenReturn(link);
        var request = new MockHttpServletRequest();
        request.addHeader("Referer", "https://referrer.example/page");
        request.addHeader("User-Agent", "Mozilla/5.0 (test agent)");

        var response = controller.redirect("aaaaaaa", request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(response.getHeaders().getLocation()).hasToString("https://example.com/target");
        verify(recorder).record(7L, "https://referrer.example/page", "Mozilla/5.0 (test agent)");
    }

    @Test
    void should_record_click_with_null_metadata_when_headers_are_absent() {
        var link = persistedLink("aaaaaaa", 7L, "https://example.com/target");
        when(service.findByCode("aaaaaaa")).thenReturn(link);

        controller.redirect("aaaaaaa", new MockHttpServletRequest());

        verify(recorder).record(eq(7L), eq(null), eq(null));
    }

    @Test
    void should_not_record_anything_and_propagate_404_for_unknown_code() {
        when(service.findByCode("missing"))
                .thenThrow(new ResourceNotFoundException("ShortLink", "missing"));

        assertThatThrownBy(() -> controller.redirect("missing", new MockHttpServletRequest()))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(recorder);
    }

    @Test
    void should_not_record_anything_and_propagate_410_for_expired_code() {
        when(service.findByCode("deadbeef")).thenThrow(new LinkExpiredException("deadbeef"));

        assertThatThrownBy(() -> controller.redirect("deadbeef", new MockHttpServletRequest()))
                .isInstanceOf(LinkExpiredException.class);
        verifyNoInteractions(recorder);
    }

    @Test
    void should_still_redirect_when_the_click_insert_fails() {
        // real recorder backed by a throwing repository — the failure must be swallowed
        ClickEventRepository repository = mock(ClickEventRepository.class);
        when(repository.save(any()))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("boom"));
        var controller = new ShortLinkController(service,
                new ClickEventRecorder(repository, Clock.fixed(NOW, ZoneOffset.UTC)));
        var link = persistedLink("aaaaaaa", 7L, "https://example.com/target");
        when(service.findByCode("aaaaaaa")).thenReturn(link);

        var response = controller.redirect("aaaaaaa", new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(response.getHeaders().getLocation()).hasToString("https://example.com/target");
        verify(repository).save(any());
    }

    private static ShortLink persistedLink(String code, Long id, String url) {
        var link = new ShortLink(code, url, NOW, null);
        ReflectionTestUtils.setField(link, "id", id);
        return link;
    }
}
