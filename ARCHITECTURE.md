# Krikbuzz Live architecture

This document describes the code in this repository. The backend uses feature-owned packages with small controller, service, repository, entity, and DTO areas where they are useful. The React client keeps the existing visual design and separates page composition from feature panels and transport code.

## System view

```mermaid
flowchart LR
  Browser[React client] -->|HTTP and bearer JWT| Api[Spring MVC controllers]
  Browser -->|ball and event sockets| Hub[WebSocket handlers and hubs]
  Browser --> Worker[Service worker]
  Api --> Service[Feature services]
  Service --> Repository[Spring Data repositories]
  Repository --> Database[H2 local or PostgreSQL]
  Simulator[Demo match simulator] --> Service
  Service -->|persisted ball event| Hub
  Hub -->|publish ball event| Redis[Optional Redis PubSub]
  Redis -->|relay to other node| Hub
  Service -->|optional server request| Gemini[Gemini API]
  Service -->|optional wicket delivery| Push[Web Push provider]
```

Production builds the Vite app into static resources and serves it from the Spring Boot process. Same-origin deployment therefore needs no separate frontend API URL.

## Backend packages

The root package is `com.krikbuzz.live`.

| Package | Responsibility |
|---|---|
| `auth` | Signup/login use cases, auth DTOs, and optional admin account seeding. |
| `security` | JWT parsing/filtering, authenticated principal, password and route policy. |
| `match` | Match and ball model, persistence, ball append, score derivation, match APIs, and innings summary. |
| `simulator` | Demo match delivery planning and simulator startup/lifecycle. It appends balls through the match service. |
| `realtime` | WebSocket handlers, session queues, replay handoff, event fanout, and optional Redis ball relay. |
| `prediction` | Prediction endpoints, input rules, over lock/scoring, and leaderboard queries. |
| `chat` | Chat API, persisted messages, rate limiting, moderation, and event publishing. |
| `ask` | Question classification and answers composed from stored match facts. |
| `commentary` / `ai` | Ball-only commentary, deterministic fallback, Gemini client, and request budget. |
| `push` | Public VAPID key endpoint, subscription API/service/repository, and wicket delivery. |
| `api` / `health` | Shared HTTP error mapping and health endpoint. |

Controllers parse/validate requests and delegate. Services own use cases and transaction boundaries. Repositories perform persistence. Entities are not returned directly by the match, auth, prediction, chat, or ask APIs; DTOs carry those public shapes. Push subscription ownership checks and HTTPS endpoint validation live in `PushSubscriptionService`, not the controller.

## Main request paths

### Ball storage and scoreboard

The simulator plans a delivery and calls the match ball service. The service reads the latest stored sequence, assigns the next sequence, persists the ball, then publishes a `BallAppendedEvent`. Scoreboard values are derived from stored deliveries. Legal balls advance the legal-ball count; wides and no-balls do not. `BallService.append` is synchronized within one JVM, so concurrent calls on one instance are serialized and the database remains the sequence source rather than an in-memory counter. This is not a distributed lock: two application instances can race for the next sequence. The unique match/sequence constraint can reject a collision, but there is no retry or single simulator leader yet. Before enabling multiple simulator instances, add database-level coordination and elect one simulator leader.

### WebSocket live delivery and replay

The browser loads the ball page and remembers its highest `seq`, then opens `/ws?matchId=<id>&since=<seq>`. The server registers the connection before reading replay rows. Live events arriving during replay are queued, then emitted after the replay, preventing a gap between history and live delivery. On a browser socket close, `useMatchLive` reconnects with the latest sequence; the server replays what was missed. Redis is optional: a publishing node tags its event with a node id, and other nodes relay it locally while ignoring their own publish to avoid duplicates. Redis is for live fanout; the database remains the replay source.

The second socket, `/ws/events?matchId=<id>`, carries typed chat/commentary events. It is separate from the sequenced ball contract. On connection and reconnect, the client fetches chat rows newer than its last message id and merges them with socket events to avoid a chat gap or duplicate rows.

### Predictions and chat

Prediction requests carry innings, over, and one of `0-5`, `6-10`, or `11+`. Server-side rules lock a call once an over begins and prevent a duplicate user call for the same over. Scoring awards 10 for the right bucket and 3 for a neighboring bucket. Chat is authenticated, checked by the limiter and deterministic rules first, then by an exact `ALLOW`/`BLOCK` Gemini classification when a key and call budget are available. Missing keys, budget exhaustion, malformed output, and provider failure fall back to the deterministic rules. A blocked message keeps the existing HTTP 422 response. The chat text is sent to Gemini when AI moderation is enabled.

### AI and innings recap

Commentary is initiated after ball persistence and cannot delay the stored ball. Gemini is optional; a deterministic template can be used when the key is absent, budget is spent, or a request fails. Ask the Match reads match facts and composes supported answers from those facts; it refuses unsupported questions instead of asking a model to invent values. The innings summary endpoint returns three highlights derived from the scorecard and can optionally use the AI phrasing path.

### Push notifications

After sign-in, the browser requests notification permission, reads the public VAPID key, creates a browser subscription, then posts it to `/api/push/subscriptions`. The controller delegates to `PushSubscriptionService`, which accepts HTTPS endpoints only from the standard Google, Mozilla, Apple, and Windows browser push services, then associates the endpoint with the authenticated user. This keeps the sender from posting to arbitrary hosts. A wicket event starts push delivery independently of ball storage. Provider failures are logged by match and subscription id without logging the endpoint or credentials, so they cannot undo or block the ball. Redis publish failures are warning-logged at most once every 30 seconds per node; malformed Redis messages are debug-logged. A user can delete their own subscription; another user's subscription is not deleted.

## Frontend structure

```text
frontend/src/
  main.jsx                         page composition and top-level navigation
  services/api.js                  fetch, bearer token, validation errors, WebSocket base URL
  services/session.js              token/user persistence, expiry and logout
  services/session.test.js         session lifecycle tests using Node's test runner
  services/push.js                 browser push subscription setup
  hooks/useMatchLive.js            initial snapshot, ball/event sockets, reconnect
  features/auth/AuthForm.jsx       login and signup interaction
  features/match/Scoreboard.jsx    scoreboard, recap, and ball feed
  features/predictions/            prediction panel
  features/chat/                   fan chat and leaderboard panel
  features/ask/                    Ask the Match and voice input
  style.css                        existing responsive visual system
```

`main.jsx` selects the match and active panel and owns the authenticated session/account menu. Feature components own their local form state and call the shared API helper. `useMatchLive` owns the snapshot and WebSocket lifetime, reconnects both sockets, replays missed balls and chat, and returns updates to chat and leaderboard state. The API helper adds the saved bearer token consistently and provides readable HTTP/validation errors. The service worker handles the offline shell and displays background push events.

The match list DTO includes team rosters used to present fixture-specific player choices. The frontend derives batting/bowling aggregates and crease candidates only from recorded deliveries and roster order; it labels unavailable crease state rather than claiming an undetermined batter is current.

## Data and operations

JPA entities include user, match, ball, prediction, chat message, and push subscription. Local H2 is for development; use persistent PostgreSQL for deployment. `ddl-auto=update` is configured, so a production schema migration process should be introduced before making incompatible schema changes. Redis, Gemini, and Web Push are optional integrations configured by environment variables. Never put private values in frontend variables or Git.

Run locally with Java 21, Maven, and Node 20+: set `JWT_SECRET`, run `mvn spring-boot:run` in `backend`, then `npm install` and `npm run dev` in `frontend`. Run backend checks with `mvn test`, frontend session checks with `npm test`, and the production bundle check with `npm run build`. The root `DockerFile` builds the frontend and packages it with the backend for Render's Docker web service.

## Scale limits and verification boundaries

Redis fanout helps multiple app instances distribute live balls. It does not elect a single simulator, coordinate cross-instance sequence allocation, share the in-memory chat limiter or AI budget, or increase database write capacity. At high connection counts, socket memory, outbound bandwidth, replay reads, and synchronized ball writes need load testing and likely partitioning/batching. A local test suite cannot prove Render uptime, real provider push delivery, Redis two-node behavior, or the evaluation's 50-client latency. Those need configured services and a live deployment test.
