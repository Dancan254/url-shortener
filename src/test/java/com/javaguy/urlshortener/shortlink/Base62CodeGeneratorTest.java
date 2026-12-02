package com.javaguy.urlshortener.shortlink;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class Base62CodeGeneratorTest {

    private final Base62CodeGenerator generator = new Base62CodeGenerator();

    @Test
    void should_generate_only_base62_characters_at_length_7() {
        var codes = IntStream.range(0, 10_000).mapToObj(i -> generator.generate());

        assertThat(codes).allMatch(code -> code.matches("[0-9A-Za-z]{7}"));
    }

    @Test
    void should_generate_unique_codes_across_many_samples() {
        var codes = IntStream.range(0, 10_000)
                .mapToObj(i -> generator.generate())
                .collect(Collectors.toSet());

        assertThat(codes).hasSize(10_000);
    }

    @Test
    void should_use_every_alphabet_character_across_samples() {
        var expected = Base62CodeGenerator.ALPHABET.chars().mapToObj(c -> (char) c).collect(Collectors.toSet());
        var used = IntStream.range(0, 50_000)
                .mapToObj(i -> generator.generate())
                .flatMap(code -> code.chars().mapToObj(c -> (char) c))
                .collect(Collectors.toSet());

        assertThat(used).containsExactlyInAnyOrderElementsOf(expected);
    }
}
