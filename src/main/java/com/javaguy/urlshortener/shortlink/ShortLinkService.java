package com.javaguy.urlshortener.shortlink;

import java.time.Clock;
import java.time.Instant;

import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShortLinkService {

    static final int MAX_CODE_ATTEMPTS = 5;

    private final ShortLinkRepository repository;
    private final Base62CodeGenerator codeGenerator;
    private final ShortLinkCreator creator;
    private final Clock clock;

    public ShortLinkService(ShortLinkRepository repository,
                            Base62CodeGenerator codeGenerator,
                            ShortLinkCreator creator,
                            Clock clock) {
        this.repository = repository;
        this.codeGenerator = codeGenerator;
        this.creator = creator;
        this.clock = clock;
    }

    public ShortLink create(String originalUrl, Long ttlSeconds) {
        var expiresAt = resolveExpiry(ttlSeconds);
        for (int attempt = 1; attempt <= MAX_CODE_ATTEMPTS; attempt++) {
            var now = Instant.now(clock);
            var link = new ShortLink(codeGenerator.generate(), originalUrl, now, expiresAt);
            try {
                return creator.saveNew(link);
            } catch (DataIntegrityViolationException ex) {
                // code already taken — regenerate and try again
            }
        }
        throw new CodeCollisionException(MAX_CODE_ATTEMPTS);
    }

    public ShortLink findByCode(String code) {
        var link = repository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("ShortLink", code));
        if (link.isExpired(Instant.now(clock))) {
            throw new LinkExpiredException(code);
        }
        return link;
    }

    /** Hard-deletes every link whose expiry has passed. Returns how many rows were removed. */
    @Transactional
    public long purgeExpired() {
        return repository.deleteByExpiresAtBefore(Instant.now(clock));
    }

    private Instant resolveExpiry(Long ttlSeconds) {
        if (ttlSeconds == null) {
            return null; // never expires
        }
        return Instant.now(clock).plusSeconds(ttlSeconds);
    }
}
