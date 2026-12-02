package com.javaguy.urlshortener.shortlink;

import java.util.Optional;

import com.javaguy.urlshortener.shared.exception.ErrorKind;
import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShortLinkServiceTest {

    private final ShortLinkRepository repository = mock(ShortLinkRepository.class);
    private final Base62CodeGenerator generator = mock(Base62CodeGenerator.class);
    private final ShortLinkCreator creator = mock(ShortLinkCreator.class);
    private final ShortLinkService service = new ShortLinkService(repository, generator, creator);

    @Test
    void should_retry_with_a_new_code_when_unique_constraint_is_violated() {
        var url = "https://example.com/very/long/path";
        var saved = new ShortLink("bbbbbbb", url);
        when(generator.generate()).thenReturn("aaaaaaa", "bbbbbbb");
        when(creator.saveNew(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate key value for code"))
                .thenReturn(saved);

        var link = service.create(url);

        assertThat(link.getCode()).isEqualTo("bbbbbbb");
        verify(creator, times(2)).saveNew(any());
    }

    @Test
    void should_throw_code_collision_exception_after_max_attempts() {
        when(generator.generate()).thenReturn("aaaaaaa");
        when(creator.saveNew(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate key value for code"));

        assertThatThrownBy(() -> service.create("https://example.com"))
                .isInstanceOfSatisfying(CodeCollisionException.class,
                        ex -> assertThat(ex.getKind()).isEqualTo(ErrorKind.CONFLICT));
        verify(creator, times(ShortLinkService.MAX_CODE_ATTEMPTS)).saveNew(any());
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
}
