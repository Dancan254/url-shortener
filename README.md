# url-shortener

REST API and minimal web UI for shortening URLs.

## What this is
Hand a long URL to the API and get back a short link like `http://localhost:8080/r/aB3xK9m`.
Share the short link — anyone who opens it is redirected (302) to the original URL. Built as a
small, clean Spring Boot 4 service: one entity, one feature slice, real database, real tests.

## Architecture

Component flow through the single feature slice:
```mermaid
flowchart LR
  Client -->|"POST /api/short-links / GET /r/{code}"| Controller[ShortLinkController]
  Controller -->|calls| Service[ShortLinkService]
  Service -->|generates code| Generator[Base62CodeGenerator]
  Service -->|reads/writes| Repository[ShortLinkRepository]
  Repository -->|JPA| DB[(PostgreSQL)]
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
curl -X POST localhost:8080/api/short-links \
  -H "Content-Type: application/json" \
  -d '{"url": "https://example.com/very/long/path"}'
```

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
- Not implemented yet: click analytics, rate limiting, expiration of links.
