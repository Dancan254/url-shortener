package com.javaguy.urlshortener.shared.exception;

public abstract class BaseException extends RuntimeException {

    private final ErrorKind kind;
    private final String title;
    private final String code;

    protected BaseException(ErrorKind kind, String title, String message) {
        this(kind, title, message, null);
    }

    protected BaseException(ErrorKind kind, String title, String message, String code) {
        super(message);
        this.kind = kind;
        this.title = title;
        this.code = code;
    }

    public ErrorKind getKind() { return kind; }

    public String getTitle() { return title; }

    /** Optional stable machine-readable code, surfaced as a ProblemDetail extension property. */
    public String getCode() { return code; }
}
