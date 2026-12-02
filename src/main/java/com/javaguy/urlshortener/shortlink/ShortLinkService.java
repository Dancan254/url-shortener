package com.javaguy.urlshortener.shortlink;

import com.javaguy.urlshortener.shared.exception.ResourceNotFoundException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class ShortLinkService {

    static final int MAX_CODE_ATTEMPTS = 5;

    private final ShortLinkRepository repository;
    private final Base62CodeGenerator codeGenerator;
    private final ShortLinkCreator creator;

    public ShortLinkService(ShortLinkRepository repository,
                            Base62CodeGenerator codeGenerator,
                            ShortLinkCreator creator) {
        this.repository = repository;
        this.codeGenerator = codeGenerator;
        this.creator = creator;
    }

    public ShortLink create(String originalUrl) {
        for (int attempt = 1; attempt <= MAX_CODE_ATTEMPTS; attempt++) {
            var link = new ShortLink(codeGenerator.generate(), originalUrl);
            try {
                return creator.saveNew(link);
            } catch (DataIntegrityViolationException ex) {
                // code already taken — regenerate and try again
            }
        }
        throw new CodeCollisionException(MAX_CODE_ATTEMPTS);
    }

    public ShortLink findByCode(String code) {
        return repository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("ShortLink", code));
    }
}
