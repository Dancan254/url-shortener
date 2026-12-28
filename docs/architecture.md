[← Back to the README](../README.md)

# Architecture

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

## Project structure
Packaged by feature — one package per domain entity, each with its own
`controller → service → repository`; a `shared` package holds the exception hierarchy and config.
No layer skipping, entities never leave the service layer.
