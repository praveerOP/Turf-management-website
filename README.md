# Turf Management System

[![CI](https://github.com/praveerOP/Turf-management-website/actions/workflows/ci.yml/badge.svg)](https://github.com/praveerOP/Turf-management-website/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)

A sports-venue booking platform: customers pick a turf, see **live hour-by-hour availability**, book a slot and
buy equipment, and the server computes every bill. Built with Spring Boot, PostgreSQL and Redis.

**Live demo:** https://turf-management-system-50qe.onrender.com (free tier: the first request after ~15 idle minutes takes about a minute while the
container wakes up)

| Booking with live slot grid | Equipment shop | Bookings & orders |
|---|---|---|
| ![Booking](docs/screenshots/booking.jpg) | ![Shop](docs/screenshots/shop.jpg) | ![My bookings](docs/screenshots/my-bookings.jpg) |

## What it does

- **Real-time slot availability.** Each turf shows a grid of 1-hour slots for a chosen day. When anyone books
  or cancels, every open browser on that turf updates within a second over WebSocket (STOMP over SockJS).
- **Double booking is impossible.** A Redis distributed lock plus a PostgreSQL exclusion constraint, covered by
  concurrency tests (see [Concurrency](#concurrency-how-double-booking-is-prevented)).
- **Equipment shop.** Cart, checkout and cancellation; stock can never go negative, even with concurrent buyers.
- **Automated billing.** Booking price = hours × hourly rate, snapshotted at booking time; orders get line
  totals, 10% tax and a total. Clients only send ids and quantities, never prices.
- **Validation and errors.** Bean Validation on every request; all errors come back as RFC 9457
  `application/problem+json` with per-field messages (400 invalid input, 404, 409 conflict, 422 business rule,
  503 busy).

## Architecture

```mermaid
flowchart LR
    B[Browser<br/>HTML + JS] -- REST /api --> C[Spring MVC controllers]
    B <-- STOMP /ws --> W[WebSocket broker]
    C --> S[Services]
    S -- "SET NX PX lock<br/>per turf per day" --> R[(Redis)]
    S -- "@Cacheable catalog" --> R
    S -- JPA / SQL --> P[(PostgreSQL<br/>source of truth)]
    S -- after commit --> W
```

| Layer | Choice | Why |
|---|---|---|
| Source of truth | PostgreSQL + Flyway migrations | Transactions, constraints, and an exclusion constraint for time ranges |
| Locking | Redis `SET key token NX PX ttl` + Lua compare-and-delete | Serialises competing bookings across app instances |
| Caching | Spring Cache on Redis, 10 min TTL, evicted on stock changes | Turf and equipment lists are read on every page view and rarely change |
| Real time | Spring WebSocket, STOMP, published `AFTER_COMMIT` | Clients are never told about a booking that later rolled back |
| API errors | `@RestControllerAdvice` → `ProblemDetail` | One consistent error format for the UI |

Code layout (package by feature):

```
src/main/java/com/turfmanagement/
├── booking/   BookingService (lock + tx + constraint), availability, REST, WebSocket notifier
├── shop/      equipment catalog (cached), orders with atomic stock updates
├── turf/      turf catalog (cached)
├── lock/      RedisLockService
├── common/    exceptions, ProblemDetail handler, money rounding
└── config/    cache, WebSocket, clock, DATABASE_URL parsing
src/main/resources/
├── db/migration/   V1 schema (incl. exclusion constraint), V2 seed data
└── static/         frontend (served by Spring Boot)
```

## Concurrency: how double booking is prevented

`POST /api/bookings` goes through three layers:

1. **Redis lock per turf per day** (`lock:booking:turf:{id}:{date}`). `SET NX` makes acquisition atomic, the TTL
   means a crashed instance can't hold the slot forever, and release is a Lua script that deletes the key only if
   it still holds this request's random token. That way a request whose lease expired can't release someone
   else's lock. Waiters retry with jitter for up to 3 s, then get `503 Retry-After`.
2. **Check and insert inside a transaction.** While holding the lock, the service checks for an overlapping
   CONFIRMED booking (`start < otherEnd AND end > otherStart`) and inserts. The transaction **commits before the
   lock is released**, so the next holder always sees the new row.
3. **PostgreSQL exclusion constraint, the final guarantee:**
   ```sql
   EXCLUDE USING gist (turf_id WITH =, tsrange(start_time, end_time, '[)') WITH &&) WHERE (status = 'CONFIRMED')
   ```
   A lock lease can expire while its holder is paused (GC, slow query), and Redis can be down. In both cases the
   database still refuses an overlapping row, and the service turns that into a clean `409`. If Redis is
   unreachable the service deliberately *fails open* and relies on this constraint.

The lock keeps contention cheap and the answers clean. The constraint is what guarantees correctness. Both are
tested in [`BookingConcurrencyIT`](src/test/java/com/turfmanagement/booking/BookingConcurrencyIT.java): 24 threads
race for the same slot and exactly one wins. With the lock, every loser is turned away by the cheap overlap check
and none reaches the constraint. A second run removes both the lock *and* the overlap check, which is the
worst-case race, and the exclusion constraint alone still lets exactly one booking through.

**Shop stock** uses a different technique on purpose: a single conditional statement,
`UPDATE equipment SET stock = stock - :qty WHERE id = :id AND stock >= :qty`. The row lock taken by `UPDATE`
serialises buyers, so no distributed lock is needed. Lines are processed in id order (no deadlocks), and any
line that fails rolls back the whole order.

## Run it locally

Requires Docker and JDK 21 (the Maven wrapper downloads Maven).

```bash
docker compose up --build          # PostgreSQL + Redis + app → http://localhost:8080
```

Or run the app from source against the containers:

```bash
docker compose up -d postgres redis
./mvnw spring-boot:run
```

Tests (start their own PostgreSQL and Redis with Testcontainers; Docker must be running):

```bash
./mvnw verify
```

### Configuration

| Variable | Default | Meaning |
|---|---|---|
| `DATABASE_URL` | local compose DB | `postgres://user:pass@host:5432/db?sslmode=require` (Neon/Render style URLs are converted to JDBC) |
| `REDIS_URL` | `redis://localhost:6379` | Redis / Render Key Value URL |
| `APP_ZONE` | `America/New_York` | Venue time zone ("today", past slots, opening hours) |
| `PORT` | `8080` | HTTP port |

## API

| Method | Path | Description |
|---|---|---|
| GET | `/api/turfs` | Active turfs (cached) |
| GET | `/api/turfs/{id}/availability?date=YYYY-MM-DD` | Hourly slots: booked / past / free |
| POST | `/api/bookings` | `{turfId, customerName, customerEmail, customerPhone, date, startHour, hours}` → 201 with bill, 409 if taken |
| GET | `/api/bookings/{id}` | Booking / invoice |
| GET | `/api/bookings?email=` | A customer's bookings |
| POST | `/api/bookings/{id}/cancel` | `{customerEmail}`; only before the booking starts |
| GET | `/api/equipment` | Catalog with stock (cached) |
| POST | `/api/orders` | `{customerName, customerEmail, customerPhone, items:[{equipmentId, quantity}]}` → 201 with bill, 409 if out of stock |
| GET | `/api/orders?email=` · `/api/orders/{id}` | A customer's orders |
| POST | `/api/orders/{id}/cancel` | `{customerEmail}`; restores stock |
| GET | `/actuator/health` | Health check |

Business rules: opening hours 06:00–23:00 (venue time), whole-hour bookings of 1–4 hours, up to 30 days ahead.

## Deployment

Runs on Render's free tier as a Docker web service with a free Render Key Value (Redis) instance, defined in
[`render.yaml`](render.yaml). PostgreSQL is a free Neon database. Flyway creates the schema and seed data on
first start. Every push to `main` runs the [CI workflow](.github/workflows/ci.yml): build, all tests, and a Docker
image build.

## Known limitations and next steps

- No authentication: a booking is looked up and cancelled with its email (plus an unguessable id for
  cancellation). Next step: Spring Security with customer accounts and an admin role for managing turfs.
- The lock is single-node Redis, which is fine here because the database constraint is the real guarantee.
  Redlock would only matter if the lock alone had to be correct.
- The WebSocket broker is in-memory, so it works for one instance. With several instances, relay through
  Redis pub/sub or a real broker.
- No payment gateway: bills are computed and shown, and payment happens at the venue.

## License

MIT
