package com.javaguy.urlshortener.shortlink;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// each attempt gets its own transaction so a unique-constraint failure rolls back cleanly
// instead of poisoning the persistence context for the retry
@Component
public class ShortLinkCreator {

    private final ShortLinkRepository repository;

    public ShortLinkCreator(ShortLinkRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ShortLink saveNew(ShortLink link) {
        return repository.saveAndFlush(link);
    }
}
