package com.javaguy.urlshortener.shortlink;

import com.javaguy.urlshortener.shared.exception.BaseException;
import com.javaguy.urlshortener.shared.exception.ErrorKind;

public class LinkExpiredException extends BaseException {

    public LinkExpiredException(String code) {
        super(ErrorKind.GONE, "Link Expired", "Short link has expired: " + code, "LINK_EXPIRED");
    }
}
