package com.javaguy.urlshortener.shortlink;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ShortLinkRepository extends JpaRepository<ShortLink, Long> {

    Optional<ShortLink> findByCode(String code);

    long deleteByExpiresAtBefore(Instant cutoff);
}
