# url-shortener

REST API and minimal web UI for shortening URLs.

## What this is
Hand a long URL to the API and get back a short link like `http://localhost:8080/r/aB3xK9m`.
Share the short link — anyone who opens it is redirected (302) to the original URL, and each
redirect is counted. Built as a small, clean Spring Boot 4 service: a few feature slices, a real
database, real tests.

## Architecture

Component flow through the feature slices:
```mermaid
flowchart LR
  Client -->|"POST /api/short-links"| Controller[ShortLinkController]
  Client -->|"GET /r/{code}"| Controller
  Client -->|"GET /api/short-links/{code}/stats"| StatsController["ClickStatsController"]
  Controller -->|calls| Service[ShortLinkService]
  Service -->|generates code| Generator[Base62CodeGenerator]
  Service -->|reads/writes| Repository[ShortLinkRepository]
  Service -->|checks expiry via| Clock[(Clock)]
  Repository -->|JPA| DB[(PostgreSQL)]
  Scheduler[ExpiredLinkCleanup] -->|"hard-deletes expired rows"| Service
  Controller -->|"records click on 302 via"| Recorder["ClickEventRecorder"]
  Recorder -->|writes| ClickRepo["ClickEventRepository"]
  StatsController -->|queries| ClickRepo
  ClickRepo -->|JPA| DB
  Controller -.->|on error| Handler[GlobalExceptionHandler]
  Handler -.->|returns ProblemDetail| Client
```

Creating a short link, end to end:
```mermaid
sequenceDiagram
  participant C as Client
  participant Ctl as ShortLinkController
  participant Svc as ShortLinkService
  participant Gen as Base62CodeGenerator
  participant Repo as ShortLinkRepository
  participant DB as PostgreSQL
  C->>Ctl: POST /api/short-links {"url": "https://example.com/very/long/path"}
  Ctl->>Svc: create(url)
  Svc->>Gen: generate()
  Gen-->>Svc: code (e.g. aB3xK9m)
  Svc->>Repo: save(ShortLink)
  Repo->>DB: INSERT INTO short_links
  DB-->>Repo: row
  Repo-->>Svc: ShortLink
  Svc-->>Ctl: ShortLinkResponse
  Ctl-->>C: 201 Created {code, shortUrl, originalUrl, createdAt}
  Note over Ctl,C: on failure, GlobalExceptionHandler returns ProblemDetail
```

## Tech stack
Java 25 · Spring Boot 4.2 · Spring Framework 7 · PostgreSQL 18 · Flyway · OpenTelemetry (OTLP) · Grafana LGTM · Testcontainers · Docker

## Getting started
```bash
./mvnw spring-boot:test-run   # app on :8080 + Postgres and Grafana LGTM started for you
./mvnw test                   # integration tests against a real Postgres via Testcontainers
```
`test-run` prints the Grafana URL on startup — traces, metrics, and logs from the running app land
there with no extra configuration.

## Project structure
Packaged by feature — one package per domain entity, each with its own
`controller → service → repository`; a `shared` package holds the exception hierarchy and config.
No layer skipping, entities never leave the service layer.

## API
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

## Architecture decisions
- [ADR-0001](docs/adr/0001-package-by-feature-monolith.md) — Package-by-feature monolith over microservices

## Testing
Integration tests run against a real PostgreSQL via Testcontainers — `./mvnw test`, no manual DB setup.

## Status
- Built: ShortLink entity + Flyway schema, shared ProblemDetail error handling, Testcontainers
  integration-test base, OTel wiring (traces, metrics, logs), Dockerfile, CI.
- Built (feature/backend-url-shortener): `POST /api/short-links` (validated create, `201` with
  `{code, shortUrl, originalUrl, createdAt}`; `shortUrl` from the request's Host header) and
  `GET /r/{code}` (`302` to the original URL, `404` ProblemDetail for unknown codes), backed by a
  collision-safe 7-char Base62 code generator. Resubmitting the same URL mints a new code each time.
- Built: static web UI (`index.html`) — create a short link from the browser and copy it.
- Built (feature/link-expiration): optional `ttl` on `POST /api/short-links` (seconds, 1..365 days,
  `400` ProblemDetail on violations); nullable `expires_at` column (Flyway V2, existing rows never
  expire); `410 Gone` ProblemDetail (`code: "LINK_EXPIRED"`) distinct from `404` on `GET /r/{code}`;
  scheduled hard-delete of expired rows (hourly, `app.short-links.cleanup-interval-ms`, runs only
  while the app runs); optional TTL field in the web UI.
- Built (feature/rate-limiting): in-memory token-bucket rate limiting on
  `POST /api/short-links` — default 10 creations/minute per client key (first hop of
  `X-Forwarded-For`, else remote address); over the limit → `429` + `Retry-After` and a
  ProblemDetail with machine code `RATE_LIMITED`; see "Rate limiting" below.
- Built (feature/click-analytics): every successful `GET /r/{code}` (302) records a click event
  (`click_events`, Flyway V3, nullable `referrer`/`user_agent`); `404`/`410` responses record
  nothing; recording is best-effort — a failed insert never breaks the redirect (error logged,
  event lost). New read-only endpoint `GET /api/short-links/{code}/stats` →
  `{code, totalClicks, lastClickedAt, clicksLast7Days}` with `404` ProblemDetail for unknown
  codes (not rate-limited). Stats lookup form in the static UI.
- No remaining roadmap features: click analytics was the last item — the roadmap is fully built.
