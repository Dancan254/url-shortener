package com.javaguy.urlshortener.shortlink;

import com.javaguy.urlshortener.shared.exception.BaseException;
import com.javaguy.urlshortener.shared.exception.ErrorKind;

public class CodeCollisionException extends BaseException {

    public CodeCollisionException(int attempts) {
        super(ErrorKind.CONFLICT, "Code Collision",
                "Could not allocate a unique short code after " + attempts + " attempts");
    }
}
