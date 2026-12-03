package com.javaguy.urlshortener.analytics;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClickEventRecorderTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final ClickEventRepository repository = mock(ClickEventRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ClickEventRecorder recorder = new ClickEventRecorder(repository, clock);

    @Test
    void should_save_event_with_clock_time_and_request_metadata() {
        recorder.record(42L, "https://referrer.example/search?q=url", "Mozilla/5.0 (test agent)");

        var captor = ArgumentCaptor.forClass(ClickEvent.class);
        verify(repository).save(captor.capture());
        var event = captor.getValue();
        assertThat(event.getShortLinkId()).isEqualTo(42L);
        assertThat(event.getClickedAt()).isEqualTo(NOW);
        assertThat(event.getReferrer()).isEqualTo("https://referrer.example/search?q=url");
        assertThat(event.getUserAgent()).isEqualTo("Mozilla/5.0 (test agent)");
    }

    @Test
    void should_store_null_referrer_and_user_agent_when_headers_are_absent() {
        recorder.record(42L, null, null);

        var captor = ArgumentCaptor.forClass(ClickEvent.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getReferrer()).isNull();
        assertThat(captor.getValue().getUserAgent()).isNull();
    }

    @Test
    void should_swallow_insert_failures_so_the_redirect_flow_is_unaffected() {
        when(repository.save(any())).thenThrow(new DataIntegrityViolationException("fk violation"));

        assertThatCode(() -> recorder.record(42L, "https://referrer.example", "agent"))
                .doesNotThrowAnyException();
        verify(repository).save(any());
    }
}
