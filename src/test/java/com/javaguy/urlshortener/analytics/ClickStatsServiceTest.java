package com.javaguy.urlshortener.analytics;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import com.javaguy.urlshortener.shared.exception.ErrorKind;
import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;
import com.javaguy.urlshortener.shortlink.ShortLink;
import com.javaguy.urlshortener.shortlink.ShortLinkRepository;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClickStatsServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final ShortLinkRepository shortLinkRepository = mock(ShortLinkRepository.class);
    private final ClickEventRepository clickEventRepository = mock(ClickEventRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ClickStatsService service =
            new ClickStatsService(shortLinkRepository, clickEventRepository, clock);

    @Test
    void should_throw_not_found_for_unknown_code() {
        when(shortLinkRepository.findByCode("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getStats("missing"))
                .isInstanceOfSatisfying(ResourceNotFoundException.class,
                        ex -> assertThat(ex.getKind()).isEqualTo(ErrorKind.NOT_FOUND));
    }

    @Test
    void should_aggregate_total_last_click_and_recent_window_for_the_links_events() {
        var link = persistedLink("aaaaaaa", 7L);
        when(shortLinkRepository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));
        when(clickEventRepository.countByShortLinkId(7L)).thenReturn(9L);
        when(clickEventRepository.findTopByShortLinkIdOrderByClickedAtDesc(7L))
                .thenReturn(Optional.of(new ClickEvent(7L, NOW.minusSeconds(60), null, null)));
        when(clickEventRepository.countByShortLinkIdAndClickedAtGreaterThanEqual(eq(7L), any(Instant.class)))
                .thenReturn(3L);

        var stats = service.getStats("aaaaaaa");

        assertThat(stats.code()).isEqualTo("aaaaaaa");
        assertThat(stats.totalClicks()).isEqualTo(9L);
        assertThat(stats.lastClickedAt()).isEqualTo(NOW.minusSeconds(60));
        assertThat(stats.clicksLast7Days()).isEqualTo(3L);
        verify(clickEventRepository).countByShortLinkId(7L);
        verify(clickEventRepository).findTopByShortLinkIdOrderByClickedAtDesc(7L);
    }

    @Test
    void should_query_the_recent_window_as_now_minus_7_days() {
        var link = persistedLink("aaaaaaa", 7L);
        when(shortLinkRepository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));
        when(clickEventRepository.countByShortLinkId(anyLong())).thenReturn(0L);
        when(clickEventRepository.findTopByShortLinkIdOrderByClickedAtDesc(anyLong()))
                .thenReturn(Optional.empty());
        when(clickEventRepository.countByShortLinkIdAndClickedAtGreaterThanEqual(anyLong(), any(Instant.class)))
                .thenReturn(0L);

        service.getStats("aaaaaaa");

        var windowCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(clickEventRepository)
                .countByShortLinkIdAndClickedAtGreaterThanEqual(eq(7L), windowCaptor.capture());
        assertThat(windowCaptor.getValue()).isEqualTo(NOW.minus(ClickStatsService.RECENT_WINDOW));
    }

    @Test
    void should_return_null_last_clicked_at_when_the_link_was_never_clicked() {
        var link = persistedLink("aaaaaaa", 7L);
        when(shortLinkRepository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));
        when(clickEventRepository.countByShortLinkId(7L)).thenReturn(0L);
        when(clickEventRepository.findTopByShortLinkIdOrderByClickedAtDesc(7L))
                .thenReturn(Optional.empty());
        when(clickEventRepository.countByShortLinkIdAndClickedAtGreaterThanEqual(eq(7L), any(Instant.class)))
                .thenReturn(0L);

        var stats = service.getStats("aaaaaaa");

        assertThat(stats.totalClicks()).isZero();
        assertThat(stats.lastClickedAt()).isNull();
        assertThat(stats.clicksLast7Days()).isZero();
    }

    private static ShortLink persistedLink(String code, Long id) {
        var link = new ShortLink(code, "https://example.com", NOW.minusSeconds(3600), null);
        ReflectionTestUtils.setField(link, "id", id);
        return link;
    }
}
