# Krikbuzz Live — Architecture

This document explains how the main parts of Krikbuzz Live work together. It focuses on the path from a simulated delivery being created to a fan seeing it in the browser, along with authentication, predictions, chat, and AI-assisted features.

The application uses a React frontend and a Java Spring Boot backend. The backend owns match data and business rules. The browser displays that data and connects to the backend for live updates.

## 1. System overview

```mermaid
flowchart TD
    Browser[React browser application]
    API[Spring Boot REST API]
    Socket[WebSocket handlers]
    Services[Feature services]
    DB[(H2 or PostgreSQL)]
    Simulator[Demo match simulator]
    Redis[(Optional Redis)]
    Gemini[Optional Gemini API]
    Push[Web Push service]
    Worker[Browser service worker]

    Browser -->|HTTP and JWT| API
    Browser -->|Live ball and event connections| Socket
    Browser --> Worker
    API --> Services
    Services --> DB
    Simulator -->|Append delivery| Services
    Services -->|Publish stored ball event| Socket
    Socket <-->|Optional cross-node relay| Redis
    Services -->|Optional AI request| Gemini
    Services -->|Wicket notification| Push
```

In local development, the backend can use H2. A persistent deployment should use PostgreSQL.

The production Docker build compiles the Vite frontend and packages its output with the Spring Boot application. This allows the frontend and backend to be served from the same origin.

## 2. Main backend areas

The backend root package is `com.krikbuzz.live`.

| Package | Responsibility |
|---|---|
| `auth` | Signup, login, authentication responses, and optional admin account seeding. |
| `security` | JWT validation, authenticated users, password handling, and route security. |
| `user` | User information and roles. |
| `match` | Match and ball data, persistence, scoring, match APIs, and innings summaries. |
| `simulator` | Demo match delivery planning and simulator lifecycle. |
| `realtime` | WebSocket connections, replay, event delivery, and optional Redis relay. |
| `prediction` | Prediction submission, locking, scoring, and leaderboard queries. |
| `chat` | Fan messages, persistence, rate limiting, moderation, and chat events. |
| `ask` | Question classification and answers based on stored match facts. |
| `commentary` / `ai` | Commentary generation, Gemini integration, fallbacks, and AI request limits. |
| `push` | Browser push subscriptions and wicket notification delivery. |
| `api` / `health` | Shared API error handling and application health endpoint. |

Controllers handle incoming requests and delegate work to services. Services contain the application rules and transaction boundaries. Repositories handle database access. DTOs define the data exposed through the API instead of returning persistence entities directly.

## 3. Data model

The main persisted entities are:

- **User:** account details, password hash, and role.
- **Match:** fixture information, participating teams, and match status.
- **Ball:** a recorded delivery belonging to a match, with its sequence, innings, over, batter, bowler, runs, extras, and wicket information.
- **Prediction:** a fan's prediction for a particular match and over.
- **ChatMessage:** an accepted fan message associated with its author and match.
- **PushSubscription:** a browser subscription associated with its user.

A match and its delivery sequence form the basis of the live score history. The scoreboard is derived from recorded deliveries rather than relying on a separate browser-side score counter.

The match list also supplies team roster information used by the frontend when presenting player choices.

## 4. What happens when a ball is recorded?

The demo simulator plans a delivery and passes it to the match service.

The main flow is:

1. The simulator creates a delivery input.
2. The ball service validates the input and reads the latest stored sequence for that match.
3. It assigns the next sequence and calculates the delivery position.
4. The delivery is saved.
5. A ball-appended event is published.
6. The real-time layer sends the event to connected clients.
7. Commentary and wicket notification listeners can process the event independently.

The database is the source of truth. If a browser disconnects, the application can reconstruct the missing history from stored deliveries.

Legal-ball calculations also matter. Wides and no-balls do not normally advance the legal-ball count, while their runs still contribute to the score. The score service derives the totals from the delivery records and their extras.

### Sequence allocation trade-off

The current ball append operation is synchronized within one application instance. It reads the latest sequence from the database and assigns the next value.

That protects concurrent calls within the same JVM, but it is not a distributed lock. Two application instances could read the same latest sequence and attempt to create the same next value. The database uniqueness constraint can reject a collision, but the current design does not provide a complete distributed retry or coordination mechanism.

For multiple simulator instances, database-level coordination and a single simulator leader would be needed.

## 5. How reconnect and replay work

This is one of the most important parts of the application.

When a fan opens a match, the frontend first loads a REST snapshot. It then connects to the ball WebSocket:

```text
/ws?matchId=<id>&since=<seq>
```

The `since` value is the latest delivery sequence the browser has processed.

The server registers the connection before reading the replay records. This ordering matters. If a new ball arrives while the server is preparing replay data, the live event is queued for that connection. The server sends the missed records first and then releases the queued live events.

The client can therefore continue from its last known sequence instead of starting again or assuming that it received every event.

The browser also tracks processed sequences so that replayed or repeated events can be filtered.

The basic reconnect flow is:

```mermaid
sequenceDiagram
    participant Fan as Browser
    participant API as REST API
    participant WS as WebSocket server
    participant DB as Database

    Fan->>API: Load match snapshot
    API->>DB: Read match and score data
    DB-->>API: Stored match data
    API-->>Fan: Snapshot and latest sequence

    Fan->>WS: Connect with matchId and since sequence
    WS->>DB: Register connection and read missed balls
    DB-->>WS: Ordered replay records
    WS-->>Fan: Missed balls in sequence order
    WS-->>Fan: Queued live events
    WS-->>Fan: Continue live delivery
```

The important distinction is that a WebSocket is not the match history. It provides live delivery, while the database makes replay possible after a disconnect.

The second connection is:

```text
/ws/events?matchId=<id>
```

It carries events such as chat and commentary. Chat history is fetched using the last known message ID and merged with socket events so that reconnecting does not depend only on receiving a live message.

## 6. Authentication and authorization

Signup and login use the authentication API.

On signup, the backend hashes the password using BCrypt. On login, it verifies the password and issues a signed JWT.

The browser stores the session information and sends the token in the authorization header:

```text
Authorization: Bearer <token>
```

The JWT authentication filter validates the token and makes the authenticated user available to protected endpoints.

The security configuration distinguishes public endpoints from authenticated operations. Admin-only simulation operations require the appropriate server-side role; the frontend does not decide whether a user is an administrator.

The JWT secret must be provided through private environment configuration. It should never be committed to the repository or exposed through frontend variables.

## 7. Predictions and leaderboard

A fan predicts a score range for an over:

- `0-5`
- `6-10`
- `11+`

The backend checks the match and over state before accepting a prediction. Calls are locked once the target over has started, and duplicate submissions for the same user and target are prevented.

The scoring rules award 10 points for an exact bucket and 3 points for a neighboring bucket. The leaderboard is calculated from the stored prediction results.

The server is responsible for validating and scoring predictions. A browser submission alone cannot award points.

## 8. Fan Zone chat

Chat messages are submitted through an authenticated API.

The backend checks the message and applies its rate limit and moderation rules before saving an accepted message. Accepted messages are persisted and then published to the event WebSocket.

The rate limiter is intended to allow at most five accepted messages per user in a rolling ten-second window. Per-user synchronization protects concurrent requests within one application instance. The persisted message history is used for the rolling-window check.

There is an important scaling limitation: the per-user lock is local to a JVM. It does not coordinate requests across multiple application instances. A distributed deployment would need a shared atomic rate limiter, for example one backed by Redis.

Deterministic moderation rules are available without an AI provider. If Gemini moderation is configured, the backend can use it as an additional classification step. Provider failure or unavailable configuration should not prevent the deterministic fallback from being used.

## 9. Ask the Match and AI commentary

Ask the Match is designed around recorded match information.

The backend classifies the question, reads the relevant facts from the selected match, and builds an answer from those facts. If a requested fact is not stored or cannot be established, the answer should say so rather than inventing a value.

For example, a score or recorded top batter can be calculated from deliveries. An authoritative current crease state cannot safely be inferred if the application does not persist that state. The application should distinguish the latest recorded bowler from a confirmed current bowler.

Gemini is an optional integration. It is called by the backend, not directly by the browser. Commentary has deterministic fallback templates when the provider is unavailable, the call budget is exhausted, or a request fails.

Ball persistence does not depend on a successful AI response. AI work is kept outside the critical ball-storage path so that a provider timeout does not undo a recorded delivery.

The innings summary is also based on scorecard facts. Its highlights should be derived from recorded match data; optional AI phrasing must not introduce unsupported statistics.

### Preventing invented statistics

The key design choice is to keep match facts separate from generated wording.

The database and scoring logic provide the facts. The question-handling or AI layer can help interpret or phrase them, but it must not be treated as the source of truth for runs, wickets, player statistics, or unavailable match state.

If the underlying data cannot answer a question, the application should return an explicit limitation instead of guessing.

## 10. Frontend structure

The frontend lives under `frontend/src`.

```text
frontend/src/
  main.jsx
  services/
    api.js
    session.js
    push.js
  hooks/
    useMatchLive.js
  features/
    auth/
    match/
    predictions/
    chat/
    ask/
  style.css
```

`main.jsx` handles application composition, match selection, navigation, and the authenticated account state.

The shared API helper handles HTTP requests, bearer-token headers, and readable errors. The session module manages browser session persistence and logout.

`useMatchLive` manages the selected match's initial snapshot, ball and event WebSockets, reconnection, and replay. Feature components handle their own interface state and use the shared API layer.

The theme system defaults to light mode when there is no saved preference. The user's selection is persisted so that the theme remains consistent when the application is reopened.

The service worker supports the offline shell and browser push handling. Offline behavior should distinguish cached information from live data.

## 11. Push notifications and PWA

Push notifications are optional and depend on valid VAPID configuration and browser support.

The browser requests permission, registers the service worker, obtains the public VAPID key, creates a push subscription, and sends that subscription to the backend.

The backend associates the subscription with the authenticated user. A wicket event can then trigger notification delivery.

The private VAPID key remains on the server. Actual delivery depends on valid keys, HTTPS, browser permission, a stored subscription, and the availability of the push provider.

The PWA includes a manifest and service worker. A successful frontend build does not prove that installation and offline behavior work on every physical device or browser.

## 12. Redis and multi-instance operation

Redis is an optional integration for relaying live ball events between application instances.

The database remains the source of replay history. Redis provides event fanout; it does not replace persistence.

Redis does not currently solve every multi-instance concern. In particular, it does not automatically provide:

- A single elected simulator leader.
- Distributed delivery sequence allocation.
- A shared chat rate limiter.
- Shared AI request-budget coordination.
- More database write capacity.

These concerns need their own coordination and capacity design before running multiple instances as a horizontally scaled service.

## 13. What would break first at 100,000 fans?

The current project is a working full-stack implementation, not a load-tested 100,000-user system. A large audience would put pressure on several parts of the design.

**WebSocket connections and fanout:** A large number of open connections increases memory use, connection management work, and outbound network traffic. Sending every event to every connected fan also creates substantial fanout work.

**Database reads and writes:** Replay requests, snapshots, chat history, and simulator writes compete for database connections and query capacity. Poorly bounded replay queries could become expensive during reconnect spikes.

**Reconnect storms:** If a server or network interruption affects many fans at once, they may reconnect together and request large replay ranges. Backoff, connection limits, replay pagination, and capacity controls would become important.

**Single-instance coordination:** The current JVM-local synchronization and chat limiter are not distributed coordination mechanisms. Multiple instances need a shared strategy for sequence allocation, simulator leadership, and rate limiting.

**AI provider limits:** Sending an AI request for every delivery or fan question would introduce provider latency, quotas, and cost. AI work needs strict budgets, caching where appropriate, timeouts, and graceful fallback behavior.

A more realistic larger-scale design would introduce load-balanced application instances, shared distributed coordination, controlled WebSocket fanout, bounded replay, database indexing and capacity planning, and monitoring. It would also need repeatable load tests before making any capacity claim.

The first step is not simply adding more servers. The application must first make shared state and ownership rules safe across those servers.

## 14. Tests and verification boundaries

The recorded automated verification on 27 December 2026 includes:

- Backend: 261 tests passed.
- Frontend: 12 tests passed.
- Frontend production build: passed.

These checks provide useful evidence for the tested code paths. They do not establish that every external integration or large-scale scenario works.

The following still need dedicated runtime verification:

- Live Gemini behavior with a valid provider key.
- Redis relay between separate application instances.
- Actual browser push delivery with valid VAPID configuration.
- PWA installation and offline behavior on physical devices.
- The challenge's 50-client latency/load target.
- A 100,000-fan capacity target.
- Exhaustive browser and mobile viewport testing.

## 15. Running and deployment

For local development, use Java 21, Maven, and Node.js 20 or later.

Start the backend from `backend`:

```bash
mvn spring-boot:run
```

Start the frontend from `frontend`:

```bash
npm install
npm run dev
```

Run backend tests from `backend`:

```bash
mvn test
```

Run frontend tests and the production build from `frontend`:

```bash
npm test
npm run build
```

The root `DockerFile` builds the frontend and packages it with the Spring Boot application. For persistent deployment, configure PostgreSQL and private environment variables in the hosting provider.

Do not commit real credentials, `.env` files, database passwords, or private API keys.
