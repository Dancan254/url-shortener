# url-shortener

## What this is
REST API and minimal web UI for shortening URLs. POST a long URL, get back a short
`http://<host>/r/<code>` link; GET the short link returns a 302 redirect to the original.

## What it is NOT
No user accounts or authentication. No click analytics or rate limiting yet. The web UI is
static files only — there is no frontend build pipeline.

## Package structure
com.javaguy.urlshortener/
├── shortlink/
│   ├── ShortLink            (JPA @Entity)
│   ├── ShortLinkController
│   ├── ShortLinkService
│   ├── ShortLinkRepository
│   └── dto/
├── shared/
│   ├── exception/
│   ├── pagination/
│   └── config/
└── UrlShortenerApplication

## Key domain concepts
- **ShortLink** — a shortened URL: unique `code`, the `originalUrl` it redirects to, and `createdAt`.

## How to run
./mvnw spring-boot:test-run   # preferred — starts Postgres + Grafana LGTM via Testcontainers
./mvnw spring-boot:run        # app on :8080, expects Postgres and an OTLP collector already running

## External dependencies
- PostgreSQL 18 (local via Testcontainers)
- Grafana LGTM stack (local via Testcontainers) — OTLP metrics, traces, logs

## What's scaffolded vs. what's still to build
- Scaffolded: ShortLink entity + repository, Flyway V1 schema, shared ProblemDetail error handling,
  keyset pagination primitives, Testcontainers base, OTel log appender, Dockerfile, CI.
- Built (feature/backend-url-shortener): POST /api/short-links and GET /r/{code} endpoints,
  collision-safe Base62 code generation, request validation, unit + integration tests.
- To build: the static web UI (another agent); listing/pagination of links if ever needed.
