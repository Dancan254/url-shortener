[← Back to the README](../README.md)

# API

```bash
# create a short link (optionally expires after 3600 seconds; omit ttl to never expire)
curl -X POST localhost:8080/api/short-links \
  -H "Content-Type: application/json" \
  -d '{"url": "https://example.com/very/long/path", "ttl": 3600}'
```
- `POST /api/short-links` — body `{"url": ...}` or `{"url": ..., "ttl": <seconds>}`.
  `ttl` is optional; if given it must be between 1 and 31536000 seconds (365 days), otherwise a
  `400` ProblemDetail is returned. Response: `201` with `{code, shortUrl, originalUrl, createdAt, expiresAt}`
  (`expiresAt` is `null` when the link never expires).
- `GET /r/{code}` — `302` redirect to the original URL; `404` ProblemDetail for unknown codes;
  `410` ProblemDetail (`code: "LINK_EXPIRED"`) for expired ones. Every `302` records a click event
  (`click_events` table, Flyway V3) with the request's `Referer` and `User-Agent` headers when
  present; `404`/`410` responses record nothing.
- `GET /api/short-links/{code}/stats` — click analytics for a code. Response: `200` with
  `{code, totalClicks, lastClickedAt, clicksLast7Days}` (`lastClickedAt` is `null` before the first
  click; `clicksLast7Days` is the rolling window from now back 7 days); `404` ProblemDetail for
  unknown codes. Not rate-limited — only link creation is throttled.

Click recording is best-effort: if the `click_events` insert fails, the redirect still succeeds
and the event is lost (the error is logged) — analytics must never break the redirect path.

curl example:
```bash
curl localhost:8080/api/short-links/aB3xK9m/stats
# {"code":"aB3xK9m","totalClicks":42,"lastClickedAt":"2026-01-08T12:00:00Z","clicksLast7Days":5}
```

Expired links are hard-deleted by a built-in `@Scheduled` cleanup (default: every hour,
`app.short-links.cleanup-interval-ms`). The cleanup runs only while the app runs — there is no
external scheduler.

## Rate limiting
Short-link creation is throttled per client with an in-memory token bucket: by default 10
creations/minute per client key (burst capacity 10), configurable via `app.rate-limit.*`
(`capacity`, `refill-amount`, `refill-period`, `header`, `enabled`). The client key is the first
hop of the `X-Forwarded-For` header when present, otherwise the remote address (header name
configurable; blank = always the remote address). Over the limit the API answers `429` with a
`Retry-After` header and a ProblemDetail carrying machine code `RATE_LIMITED`. Buckets live in
process memory, so limits apply per running instance — fine for the current single-instance
deployment, but budget headroom accordingly if you scale out (no Redis or external store).
