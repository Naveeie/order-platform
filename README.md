# order-platform

Three Spring Boot 3.3 services (Java 21) with JWT auth, built to be deployable later.

| Service | Port | Role |
|---|---|---|
| auth-service | 8081 | Registers and logs in users, signs RS256 JWTs, publishes JWKS |
| order-service | 8082 | Places and reads orders; calls inventory to reserve stock |
| inventory-service | 8083 | Stock levels; atomic reservations; admin-only stock updates |

```
client -> auth-service   (register/login -> JWT)
client -> order-service  (Bearer JWT) -> inventory-service (same JWT forwarded)
order-service, inventory-service -> auth-service /.well-known/jwks.json (verify signatures)
```

## Run locally

Postgres runs in Docker, services run from Maven. Postgres is on host port **5433**, because a local Postgres already uses 5432 on this Mac.

```bash
# 1. Start Postgres
docker-compose up -d postgres

# 2. Create the three databases (first run only; the init script is not mounted, see docker-compose.yml)
for db in auth_db inventory_db order_db; do
  docker-compose exec -T postgres psql -U platform -d platform -c "CREATE DATABASE $db;"
done

# 3. Build and test
mvn verify

# 4. Start each service (separate terminals, or nohup as below)
java -jar auth-service/target/auth-service-0.0.1-SNAPSHOT.jar
java -jar inventory-service/target/inventory-service-0.0.1-SNAPSHOT.jar
java -jar order-service/target/order-service-0.0.1-SNAPSHOT.jar
```

Everything in containers (after `mvn package`, or let Docker build):

```bash
docker-compose --profile full up -d --build
```

Default admin login (dev only, set `ADMIN_EMAIL` / `ADMIN_PASSWORD` elsewhere): `admin@example.com` / `admin12345`.

## Try it

```bash
# Register and log in
curl -X POST localhost:8081/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"user@example.com","password":"password123"}'
USER=$(curl -s -X POST localhost:8081/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"user@example.com","password":"password123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['accessToken'])")
ADMIN=$(curl -s -X POST localhost:8081/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@example.com","password":"admin12345"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['accessToken'])")

# Admin opens a sale: SKU ABC, 5 units at 10.00 (1000 cents). PUT sets the absolute stock.
curl -X PUT localhost:8083/inventory/ABC -H "Authorization: Bearer $ADMIN" \
  -H 'Content-Type: application/json' -d '{"quantity":5,"priceCents":1000}'

# User orders 2 (CONFIRMED, stock drops to 3) and 10 (REJECTED).
# Idempotency-Key is required. Reuse it to retry the same checkout; use a new one for a new purchase.
ORDER=$(curl -s -X POST localhost:8082/orders -H "Authorization: Bearer $USER" \
  -H "Idempotency-Key: $(uuidgen)" -H 'Content-Type: application/json' -d '{"sku":"ABC","quantity":2}')
curl -X POST localhost:8082/orders -H "Authorization: Bearer $USER" \
  -H "Idempotency-Key: $(uuidgen)" -H 'Content-Type: application/json' -d '{"sku":"ABC","quantity":10}'

# Pay for the confirmed order (APPROVED, order becomes PAID). Send Idempotency-Key so retries are safe.
ORDER_ID=$(echo "$ORDER" | python3 -c "import sys,json;print(json.load(sys.stdin)['id'])")
curl -X POST localhost:8082/orders/$ORDER_ID/payments -H "Authorization: Bearer $USER" \
  -H 'Idempotency-Key: pay-'$ORDER_ID

# Users cannot change stock (403)
curl -i -X PUT localhost:8083/inventory/ABC -H "Authorization: Bearer $USER" \
  -H 'Content-Type: application/json' -d '{"quantity":99,"priceCents":1000}'
```

## Swagger (OpenAPI)

Each service serves its own docs:

- auth-service: http://localhost:8081/swagger-ui.html
- order-service: http://localhost:8082/swagger-ui.html
- inventory-service: http://localhost:8083/swagger-ui.html

The raw spec is at `/v3/api-docs`. Use "Authorize" in the UI and paste an access token to call protected endpoints.

The `Idempotency-Key` headers, the response codes (201, 400, 404, 409, 410, 422, 503), and the confirm endpoint are described in the operation docs. Those come from annotations on the controllers, so they stay in sync with the code.

## Payments (mock)

`POST /orders/{id}/payments` charges a CONFIRMED order through `PaymentGateway`. No real money moves: `MockPaymentGateway` approves amounts up to `app.payments.mock-decline-above-cents` (default 100000) and declines anything above it.

- APPROVED: the order becomes PAID.
- DECLINED: the order stays CONFIRMED and can be retried.
- Replaying the same `Idempotency-Key` returns the original payment without charging again.
- A second approved payment for the same order gets 409. The order row is locked during the charge, so concurrent requests can't both pay.

## Order lifecycle

| Status | Meaning |
|---|---|
| `PENDING` | Saved, but stock is not settled yet. This only happens when inventory is unreachable. The service settles it later. |
| `CONFIRMED` | Stock is held and confirmed for this order. |
| `REJECTED` | Inventory refused it (not enough stock, unknown SKU), or the hold expired before it could be confirmed. |
| `EXPIRED` | Still `PENDING` after 15 minutes. Inventory releases any hold on its own. |
| `PAID` | Payment approved for a `CONFIRMED` order. |

Stock is taken in two steps. Placing an order first places a **hold** on the stock, which expires after 15 minutes. The order is then **confirmed**, which makes the hold permanent. A hold that is never confirmed goes back into stock when it expires, even if the order service is down at that moment, because inventory runs its own release job.

A background job in order-service (`PendingOrderReconciler`) runs every 30 seconds. It settles `PENDING` orders and marks orders past the window as `EXPIRED`.

Two settings must match, and nothing checks that they do:
- `app.holds.window` in inventory-service (default `15m`)
- `app.orders.expire-after` in order-service (default `15m`)

Idempotency keys:
- `POST /orders` requires an `Idempotency-Key` for each checkout attempt. A repeat with the same key returns the same order. The key is kept for 24 hours.
- Inventory's reservation call uses the order id as its key. A retry can't take stock twice.
- The same key with a different body returns 422.

## Observability

**Ports.** The API runs on the app ports (8081-8083). Actuator runs on separate management ports that must never be published outside the host or cluster: auth 9081, order 9082, inventory 9083.

**Health and metrics.** `GET /actuator/health/liveness` and `/actuator/health/readiness` on the management port. Kubernetes probes must target the management port. `GET /actuator/prometheus` on the management port.

**Debug endpoints.** `loggers` (change a log level live) and `threaddump` are on order-service and inventory-service. They need an ADMIN token. auth-service exposes neither, because it has no JWT resource server to check the role.

```bash
# Turn on DEBUG for order-service for live debugging, then turn it back off
curl -X POST localhost:9082/actuator/loggers/com.example.order \
  -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"configuredLevel":"DEBUG"}'
```

**Trace IDs.** Every response has an `X-Trace-Id` header. Its value appears on every log line for that request in every service the request touched, including the inventory call made by order-service. To follow one order, search the logs for its trace ID.

**Logs.** Locally, plain text lines show `[service,traceId,spanId]`. Under the `prod` Spring profile (set in `docker-compose.yml`), each line is one JSON object with `service`, `traceId`, and `spanId` fields. Tokens, passwords, and emails are never logged. Only user ids and order ids are.

**Business metrics** (on the management port's `/actuator/prometheus`):

| Metric | Meaning |
|---|---|
| `orders_placed_total{status}` | Orders placed, by final status |
| `orders_pending` | Orders still `PENDING` |
| `orders_pending_oldest_age_seconds` | Age of the oldest `PENDING` order (use this to alert on stuck orders) |
| `orders_reconciled_total{outcome}` | Reconciler results: `confirmed`, `rejected`, `expired`, `still_pending` |
| `inventory_holds_total{event}` | Holds `placed`, `confirmed`, `released` |
| `inventory_holds_active` | Holds not yet confirmed or released |
| `resilience4j_circuitbreaker_state` | Inventory circuit breaker state (order-service) |
| `resilience4j_retry_calls_total` | Retry outcomes for inventory calls (order-service) |
| `http_server_requests_seconds` | Request latency histogram, all services |

Circuit breaker state changes are also logged at WARN, for example `CLOSED2OPEN`.

## Monitoring (Prometheus and Grafana)

Start the stack with the monitoring containers:

```bash
docker compose --profile full --profile monitoring up -d --build
```

- **Prometheus:** http://localhost:9090. Its targets page (`/targets`) shows all three services as `UP`. It scrapes the management ports over the Compose network, so they are never published to the host.
- **Grafana:** http://localhost:3000, login `admin` / `admin` (local default; change it before any shared use). The Prometheus data source and the **Order platform** dashboard are provisioned automatically.

The dashboard shows pending orders, the age of the oldest pending order, active stock holds, the circuit breaker state, order and hold rates, reconciler outcomes, HTTP p95 latency, and HTTP 5xx rate.

Prometheus and Grafana configs are copied into their images. Bind mounts failed on Colima, so after changing files under `monitoring/`, rebuild with `--build`.

## Ops endpoints

- `GET /actuator/health/liveness` and `/actuator/health/readiness` (Kubernetes probes)
- `GET /actuator/prometheus` (metrics; `orders_placed_total{status}` and `payments_processed_total{status}` are custom)

## Configuration

Environment variables, with local defaults in each `application.yml`:

| Variable | Used by | Purpose |
|---|---|---|
| `AUTH_DB_URL`, `INVENTORY_DB_URL`, `ORDER_DB_URL`, `DB_USER`, `DB_PASSWORD` | all | Database connection |
| `JWT_ISSUER` | all | Expected `iss` claim, same value everywhere |
| `AUTH_JWKS_URI` | inventory, order | Where to fetch the public keys |
| `JWT_PRIVATE_KEY_PATH`, `JWT_PUBLIC_KEY_PATH` | auth | PEM key files. If unset, an ephemeral key is generated (tokens stop working on restart) |
| `INVENTORY_URL` | order | Base URL of inventory |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | auth | Bootstrap admin account |
| `SERVICE_EMAIL`, `SERVICE_PASSWORD` | auth, order | Service account for background work. auth creates it on startup. order logs in as it. |
| `AUTH_URL` | order | Base URL of auth-service, used to log in as the service account |

## Known gaps (planned next)

- **Single instance assumed for background jobs.** The reconciler and the hold release job are safe to run twice. Each row is updated with a conditional statement, so nothing is released or confirmed twice. Two instances can still race when writing order status, though.
- **The two hold windows must match** (see the order lifecycle). Nothing enforces it.
- **Default secrets are in the source.** The dev admin and service-account passwords and the JWT default are in `application.yml`. This repo is public, so override them outside local development.
- **Resilience tests run against a fake inventory server.** They cover retries on 5xx and timeouts, no retry on 4xx, the circuit opening, and recovery. Inventory being fully stopped was also checked live. Responses that are slow but arrive before the 3-second timeout are not protected: they succeed, so the circuit breaker never opens and each order waits for them. A test confirms this behavior.
- The mock gateway charges inside the database transaction. With a real provider, a failed commit after a successful charge would leave money moved with no record. That needs a provider-side idempotency key and reconciliation.
- No refresh tokens, rate limiting, or API gateway yet.
- Kafka events are not wired in.
- No central logs or distributed tracing yet, which live debugging will need.
