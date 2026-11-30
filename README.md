# Barista

**A self-hosted, PostgreSQL-backed job queue and distributed execution engine built in Java.**

![Java 21](https://img.shields.io/badge/Java-21-E76F00?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white)
![Status](https://img.shields.io/badge/Status-Active%20development-yellow?style=flat-square)

Barista is an infrastructure project for executing background jobs reliably, coordinating concurrent workers, and recovering from execution failures. It explores the engineering behind systems such as Sidekiq, Celery, and Temporal, starting with a small, explicit core rather than a large infrastructure stack.

PostgreSQL is the source of truth for job state. The project uses a modular monolith, explicit transaction boundaries, and a pluggable handler model, with the goal of scaling workers independently across processes and machines.

> **Development status:** The submission API, persistence layer, job state machine, retry policy, and claiming/execution components are implemented. Automatic worker orchestration, distributed wake-up signals, and crash recovery are under development or planned. Submitting a job does not yet start a background execution loop.

## Features

| Capability | Status |
| :--- | :--- |
| REST API for job submission and retrieval | Implemented |
| Durable PostgreSQL job storage with JSONB payloads | Implemented |
| Explicit job state machine and attempt limits | Implemented |
| Handler registration and type-based dispatch | Implemented |
| Transactional claiming with `FOR UPDATE SKIP LOCKED` | Implemented |
| Retry classification and bounded exponential backoff | Implemented |
| Execution outcome persistence | Implemented |
| Configurable worker pool and graceful shutdown | Planned |
| PostgreSQL `LISTEN / NOTIFY` with fallback polling | Planned |
| Crash recovery, leases and stale-worker protection | Planned |
| Observability and distributed load testing | Planned |

Implemented features are not necessarily fully verified under concurrent load.

## Architecture

### Current execution core

```mermaid
flowchart LR
    Client -->|HTTP| API[REST API]
    API --> Submit[SubmitJob / GetJob]
    Submit --> Repo[JobRepository]
    Claim[ClaimJob] --> Repo
    Execute[ExecuteJob] --> Registry[HandlerRegistry]
    Registry --> Handler[JobHandler]
    Execute --> Failure[HandleJobFailure]
    Execute --> Repo
    Repo --> DB[(PostgreSQL)]
```

The core separates submission, claiming, and execution into independent application operations. `ClaimJob` and `ExecuteJob` are available for a future worker to orchestrate.

### Target worker architecture

```mermaid
flowchart TD
    Client[Client] --> API[Barista API]
    API -->|Insert + notify in a transaction| DB[(Shared PostgreSQL)]
    DB -->|Wake-up signal| LA[Listener A]
    DB -->|Wake-up signal| LB[Listener B]
    subgraph A[Barista instance A - JVM]
        LA --> MA[Worker manager]
        MA --> WA[Worker thread pool]
    end
    subgraph B[Barista instance B - JVM]
        LB --> MB[Worker manager]
        MB --> WB[Worker thread pool]
    end
    WA -->|Claim / persist outcome| DB
    WB -->|Claim / persist outcome| DB
```

The target design combines multiple worker threads per JVM with independent Barista instances. Each worker-enabled instance will maintain a PostgreSQL listener and signal its local idle threads. Workers will also recheck the database on a configurable timeout to discover missed signals and jobs whose retry time has arrived.

Notifications are wake-up hints, not durable job messages. The jobs table remains authoritative.

## Job lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING: submit
    PENDING --> RUNNING: claim
    RUNNING --> SUCCEEDED: handler succeeds
    RUNNING --> RETRYING: retryable failure with attempts remaining
    RETRYING --> RUNNING: claim when eligible
    RUNNING --> DEAD: permanent failure or attempts exhausted
    SUCCEEDED --> [*]
    DEAD --> [*]
```

A newly submitted job is `PENDING`. Claiming increments its attempt count and transitions it to `RUNNING`. A handler can succeed, fail permanently, or fail with a retryable exception. Retryable failures use exponential backoff (initial delay: 2 seconds; maximum delay: 1 minute), provided attempts remain. The default attempt limit is three.

## Engineering decisions

### PostgreSQL as the source of truth

Jobs and their mutable execution state are persisted in PostgreSQL. No additional broker or cache is required for the current architecture. This keeps the initial deployment and failure model small.

### Transactional job claiming

Eligible jobs are selected using the following query shape (`?` denotes bound JDBC parameters; the type list is expanded into placeholders):

```sql
SELECT *
FROM jobs
WHERE status IN ('PENDING', 'RETRYING')
  AND available_at <= ?
  AND attempts < max_attempts
  AND type IN (...)
ORDER BY created_at ASC, id ASC
LIMIT 1
FOR UPDATE SKIP LOCKED;
```

Selection, the transition to `RUNNING`, and persistence of the new state occur in a single transaction. Competing claim transactions skip rows already locked by other workers. The transaction ends before the handler runs, so a slow handler does not hold the claim lock for its entire execution.

This protects the claiming operation, not exactly-once execution of external side effects. Crash recovery and fencing are still planned.

### Explicit failure handling

Barista distinguishes retryable failures from permanent failures. `ExecuteJob` catches handler exceptions without treating domain transition or persistence failures as handler failures. Normal execution outcomes are written back to PostgreSQL.

### Modular design

Application services depend on interfaces rather than database-specific implementations. The domain owns job transitions and retry rules; infrastructure handles persistence and, in the future, notifications.

## Technology stack

- Java 21 and Spring Boot 4
- Spring MVC, Spring JDBC, and Bean Validation
- PostgreSQL 18 and Flyway
- Maven Wrapper and Docker Compose
- JUnit, Mockito, and Spring Boot integration tests

## Getting started

Requirements: JDK 21, Docker with Compose, and Git. The Maven Wrapper is included.

```bash
git clone https://github.com/MrGray17/barista.git
cd barista
```

Create a local `.env` file in the repository root (use your own development password):

```dotenv
POSTGRES_PASSWORD=replace-with-local-password
```

Start PostgreSQL and run the application:

```bash
docker compose up -d
./mvnw spring-boot:run
```

PostgreSQL is exposed on `127.0.0.1:5433`; the application uses port `8080` by default. Flyway applies database migrations at startup. On Windows PowerShell, use `./mvnw.cmd` in place of `./mvnw`.

### Submit a job

```bash
curl -i -X POST http://localhost:8080/api/v1/jobs \
  -H 'Content-Type: application/json' \
  -d '{"type":"message.print","payload":{"message":"Hello, Barista!"}}'
```

The API returns `201 Created` with the job ID, type, status, creation time, and a `Location` header. The initial status is `PENDING`.

### Retrieve a job

```bash
curl http://localhost:8080/api/v1/jobs/<job-id>
```

Replace `<job-id>` with the UUID returned by submission. A missing job returns `404 Not Found`.

**Current limitation:** jobs submitted through the API remain pending until explicitly claimed and executed. The autonomous worker runtime is the next milestone.

### Run the tests

With PostgreSQL running and the local environment configured:

```bash
./mvnw clean test
```

Use a disposable development database for integration tests, not production data. The test suite covers domain logic and selected application/persistence behavior; concurrent claim and failure-recovery verification remain on the roadmap.

## Project structure

```text
src/main/java/com/barista/
├── job/                         # Domain model and retry policy
├── application/
│   ├── job/                     # Submission, retrieval, repository contract, failure handling
│   └── worker/                  # Claiming, execution, handler registry and handlers
├── infrastructure/
│   └── database/                # JDBC persistence
└── config/                      # Spring bean configuration

src/main/resources/db/migration/ # Flyway schema migrations
src/test/                        # Unit and integration tests
LEARNING_LOG.md                  # Engineering decisions and learning milestones
```

## Roadmap

1. **Worker runtime:** single-iteration orchestration, configurable thread pools, lifecycle management and graceful shutdown.
2. **Distributed wake-up:** PostgreSQL `LISTEN / NOTIFY`, local thread signaling, fallback checks and reconnection handling.
3. **Execution reliability:** leases, heartbeats, recovery of abandoned jobs, stale-worker protection and idempotency strategies for external effects.
4. **Verification and performance:** competing transaction tests, failure injection, queue indexes, throughput and latency benchmarks.
5. **Operations:** structured logging, metrics, execution history and a management dashboard.
6. **Advanced capabilities:** scheduled jobs, priorities and workflow composition.

## Current guarantees and limitations

Barista persists job submissions and uses transactional row locking to coordinate claims. It is not yet a production-ready queue. A worker crash or persistence failure after a claim can leave a job in `RUNNING`. At-least-once processing is a design goal that requires recovery mechanisms; exactly-once external side effects are not promised. No throughput or availability claims are made without benchmark evidence.

See the [engineering learning log](LEARNING_LOG.md) for the development history and open decisions.
