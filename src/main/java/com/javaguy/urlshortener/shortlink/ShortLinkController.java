package com.javaguy.urlshortener.shortlink;

import java.net.URI;

import com.javaguy.urlshortener.shortlink.dto.ShortLinkRequest;
import com.javaguy.urlshortener.shortlink.dto.ShortLinkResponse;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
public class ShortLinkController {

    private final ShortLinkService service;

    public ShortLinkController(ShortLinkService service) {
        this.service = service;
    }

    @PostMapping("/api/short-links")
    ResponseEntity<ShortLinkResponse> create(@Valid @RequestBody ShortLinkRequest request) {
        var link = service.create(request.url(), request.ttl());
        URI shortUrl = shortUrl(link.getCode());
        return ResponseEntity.created(shortUrl)
                .body(ShortLinkResponse.of(link, shortUrl.toString()));
    }

    @GetMapping("/r/{code}")
    ResponseEntity<Void> redirect(@PathVariable String code) {
        var link = service.findByCode(code);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(link.getOriginalUrl()))
                .build();
    }

    // host comes from the request's Host header (forwarded headers honored when configured)
    private static URI shortUrl(String code) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/r/").path(code)
                .build().toUri();
    }
}
