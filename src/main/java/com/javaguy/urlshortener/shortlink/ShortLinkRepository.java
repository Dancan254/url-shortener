package com.javaguy.urlshortener.shortlink;

import java.util.Optional;

import org.springframework.data.repository.ListCrudRepository;

public interface ShortLinkRepository extends ListCrudRepository<ShortLink, Long> {

    Optional<ShortLink> findByCode(String code);
}
