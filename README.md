[![URL Shortener. Long link in, short link out, clicks counted. A Spring Boot 4 service.](docs/images/banner.png)](#run-it)

<div align="center">

**A small, clean Spring Boot 4 service that shortens links.**<br>
It has a web page, a REST API, expiring links, click counts and tests against a real database.

### [Run it →](#run-it)

[Try it](#try-it) · [How it works](#how-it-works) · [API](docs/api.md) · [Architecture](docs/architecture.md)

</div>

## What it does

- **Shortens links** into 7-character codes, like `http://localhost:8080/r/aB3xK9m`
- **Expires them** if you ask, after anything from a second to 365 days
- **Counts clicks**, with a total, the last click and the past 7 days
- **Limits creation** to 10 links a minute per client, which you can change
- **Explains errors** in one standard format, `ProblemDetail`

## Run it

You need Java 25 and Docker.

```bash
./mvnw spring-boot:test-run   # the app, Postgres and Grafana, all started for you
```

Open http://localhost:8080 for the web page. The log prints the Grafana address, where traces, metrics and logs arrive without any setup.

## Try it

```bash
# make a short link that expires after an hour (leave out ttl to keep it forever)
curl -X POST localhost:8080/api/short-links \
  -H "Content-Type: application/json" \
  -d '{"url": "https://example.com/very/long/path", "ttl": 3600}'

# see its clicks (use the code you got back)
curl localhost:8080/api/short-links/aB3xK9m/stats
```

[Every endpoint, limit and error](docs/api.md)

## How it works

![A client creates, opens and checks links through the Spring Boot service, which stores links and clicks in PostgreSQL and sends telemetry to Grafana. An hourly job inside the app deletes expired links.](docs/images/architecture.png)

The code is packaged by feature, and each feature keeps its own controller, service and repository. Two choices worth knowing:

- **A failed click count never breaks a redirect.** The visitor still arrives, and the error is logged.
- **Rate limits live in memory,** so each running copy counts on its own. That's fine for one instance.

[Class and sequence diagrams](docs/architecture.md) · [Why one application and not microservices](docs/adr/0001-package-by-feature-monolith.md)

**Built with** Java 25 · Spring Boot 4.2 · PostgreSQL 18 · Flyway · OpenTelemetry · Grafana LGTM · Testcontainers · Docker

## Tests

```bash
./mvnw test
```

They run against a real PostgreSQL that Testcontainers starts for you.

## Who made this

**Ian Dancan** ([@your_javaguy](https://www.youtube.com/@your_javaguy)), a backend engineer in Nairobi who teaches Java and Spring Boot.
