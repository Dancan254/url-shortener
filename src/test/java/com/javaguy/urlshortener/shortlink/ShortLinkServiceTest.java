package com.javaguy.urlshortener.shortlink;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import com.javaguy.urlshortener.shared.exception.ErrorKind;
import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShortLinkServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final ShortLinkRepository repository = mock(ShortLinkRepository.class);
    private final Base62CodeGenerator generator = mock(Base62CodeGenerator.class);
    private final ShortLinkCreator creator = mock(ShortLinkCreator.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ShortLinkService service = new ShortLinkService(repository, generator, creator, clock);

    @Test
    void should_retry_with_a_new_code_when_unique_constraint_is_violated() {
        var url = "https://example.com/very/long/path";
        var saved = new ShortLink("bbbbbbb", url);
        when(generator.generate()).thenReturn("aaaaaaa", "bbbbbbb");
        when(creator.saveNew(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate key value for code"))
                .thenReturn(saved);

        var link = service.create(url, null);

        assertThat(link.getCode()).isEqualTo("bbbbbbb");
        verify(creator, times(2)).saveNew(any());
    }

    @Test
    void should_throw_code_collision_exception_after_max_attempts() {
        when(generator.generate()).thenReturn("aaaaaaa");
        when(creator.saveNew(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate key value for code"));

        assertThatThrownBy(() -> service.create("https://example.com", null))
                .isInstanceOfSatisfying(CodeCollisionException.class,
                        ex -> assertThat(ex.getKind()).isEqualTo(ErrorKind.CONFLICT));
        verify(creator, times(ShortLinkService.MAX_CODE_ATTEMPTS)).saveNew(any());
    }

    @Test
    void should_set_expiry_from_clock_and_ttl_when_creating_with_ttl() {
        when(generator.generate()).thenReturn("aaaaaaa");
        var saved = new ShortLink("aaaaaaa", "https://example.com", NOW.plusSeconds(3600));
        when(creator.saveNew(any())).thenReturn(saved);

        service.create("https://example.com", 3600L);

        var captured = ArgumentCaptor.forClass(ShortLink.class);
        verify(creator).saveNew(captured.capture());
        assertThat(captured.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(captured.getValue().getExpiresAt()).isEqualTo(NOW.plusSeconds(3600));
    }

    @Test
    void should_create_link_without_expiry_when_ttl_is_omitted() {
        when(generator.generate()).thenReturn("aaaaaaa");
        var saved = new ShortLink("aaaaaaa", "https://example.com");
        when(creator.saveNew(any())).thenReturn(saved);

        service.create("https://example.com", null);

        var captured = ArgumentCaptor.forClass(ShortLink.class);
        verify(creator).saveNew(captured.capture());
        assertThat(captured.getValue().getExpiresAt()).isNull();
    }

    @Test
    void should_return_link_when_code_exists() {
        var link = new ShortLink("aaaaaaa", "https://example.com");
        when(repository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));

        assertThat(service.findByCode("aaaaaaa")).isSameAs(link);
    }

    @Test
    void should_throw_resource_not_found_when_code_is_unknown() {
        when(repository.findByCode("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findByCode("missing"))
                .isInstanceOfSatisfying(ResourceNotFoundException.class,
                        ex -> assertThat(ex.getKind()).isEqualTo(ErrorKind.NOT_FOUND));
    }

    @Test
    void should_throw_link_expired_when_link_expiry_has_passed() {
        var link = new ShortLink("aaaaaaa", "https://example.com", NOW.minusSeconds(1));
        when(repository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));

        assertThatThrownBy(() -> service.findByCode("aaaaaaa"))
                .isInstanceOfSatisfying(LinkExpiredException.class, ex -> {
                    assertThat(ex.getKind()).isEqualTo(ErrorKind.GONE);
                    assertThat(ex.getCode()).isEqualTo("LINK_EXPIRED");
                });
    }

    @Test
    void should_treat_link_as_expired_exactly_at_its_expiry_instant() {
        var link = new ShortLink("aaaaaaa", "https://example.com", NOW);
        when(repository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));

        assertThatThrownBy(() -> service.findByCode("aaaaaaa"))
                .isInstanceOf(LinkExpiredException.class);
    }

    @Test
    void should_return_link_when_expiry_is_still_in_the_future() {
        var link = new ShortLink("aaaaaaa", "https://example.com", NOW.plusSeconds(1));
        when(repository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));

        assertThat(service.findByCode("aaaaaaa")).isSameAs(link);
    }

    @Test
    void should_never_expire_link_without_expiry_even_far_in_the_future() {
        var link = new ShortLink("aaaaaaa", "https://example.com", null, null);
        when(repository.findByCode("aaaaaaa")).thenReturn(Optional.of(link));

        assertThat(service.findByCode("aaaaaaa")).isSameAs(link);
    }

    @Test
    void should_delegate_purge_of_expired_links_to_repository() {
        when(repository.deleteByExpiresAtBefore(NOW)).thenReturn(3L);

        assertThat(service.purgeExpired()).isEqualTo(3L);
        verify(repository).deleteByExpiresAtBefore(NOW);
    }
}
