# Krikbuzz Live

A mobile-first live cricket centre built with React/Vite and a Spring Boot API. The demo match runs from the server and stores sequenced deliveries, so visitors can follow the live score and replay balls after reconnecting.

## What is implemented

- Stateless JWT signup/login with server-side FAN/ADMIN roles and BCrypt password hashing.
- Persisted matches, sequenced balls, scorecard calculations, and an always-on `demo` simulator (2 second target interval).
- `/ws?matchId=demo&since=<seq>` ball stream with replay handoff; `/ws/events` for chat events and persisted chat replay after reconnect.
- Predictions, over locking/scoring, leaderboard, chat history/send, in-memory rate limit, deterministic moderation rules, and optional budgeted Gemini moderation when configured.
- Grounded Ask the Match; optional Gemini ball commentary with deterministic fallback templates and call budget.
- Responsive match centre, login/signup/account menu/logout, accessible labels/status messages, PWA manifest/offline shell, voice question input, and opt-in browser wicket notifications. The `demo` match is explicitly labelled as simulated.

## Run locally

Requirements: Java 21, Maven, Node 20+. Run the API and Vite separately:

1. Set a private `JWT_SECRET` of 32+ characters in the shell or IDE Run Configuration. Spring does not automatically load `.env`; `.env.example` is a variable-name reference.
2. `cd backend; mvn spring-boot:run`. This repository does not include a Maven wrapper. Without database variables, local development uses ephemeral H2.
3. In another terminal: `cd frontend; npm install; npm run dev`. The Vite dev server needs API proxying or set `VITE_API_URL` to the backend origin; production serves the Vite build from Spring on one origin.
4. `cd backend; mvn test` to run the backend unit/contract suite. `cd frontend; npm test` checks session persistence/expiry/logout and `npm run build` verifies the frontend bundle.

## Configuration and secrets

Never commit real keys. Set these as Render service Environment variables (not in GitHub):

| Variable | Required | Value |
|---|---|---|
| `JWT_SECRET` | Yes | Random secret, at least 32 chars; generate with `openssl rand -base64 48` |
| `SPRING_DATASOURCE_URL` | Yes for persistent production data | `jdbc:postgresql://...` from a persistent PostgreSQL provider |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | Yes with Postgres | Credentials from that database |
| `GEMINI_API_KEY` | Optional | Google AI Studio key; add only in Render Environment. Without it, commentary and chat moderation use deterministic fallbacks |
| `REDIS_ENABLED` | Optional | Set `true` to enable cross-instance ball Pub/Sub; keep `false` for one instance |
| `REDIS_URL` | Required when Redis is enabled | Redis URL from the provider, commonly `rediss://default:password@host:port` |
| `VAPID_PUBLIC_KEY` | Optional | Public key generated with `npx web-push generate-vapid-keys` |
| `VAPID_PRIVATE_KEY` | Optional | Matching private key; keep secret in Render Environment only |
| `VAPID_SUBJECT` | Optional | Contact URI, e.g. `mailto:you@example.com` |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | Optional | Creates the admin account used for protected simulation endpoint |
| `CORS_ORIGINS` | Optional | Comma-separated frontend origins; for same-origin Render leave default or set Render URL |
| `SIMULATOR_INTERVAL_MS` | Optional | 2000 by default |

The client needs no Google key. Gemini is called only by the backend; when configured, fan chat text is sent to Gemini for moderation. Without a key, chat uses deterministic rules and commentary uses templates. For a separate frontend set `VITE_API_URL` at build time to the API origin. Never expose JWT/Gemini secrets through `VITE_*`.

## Render deployment

Deploy as a Docker web service from this repository using `DockerFile`. Add a managed PostgreSQL database and its JDBC URL/credentials to the web service environment. Set `JWT_SECRET`; optionally add Gemini/admin variables. The Docker build compiles `frontend/` and packages it into Spring static resources. Verify `/api/health`, `/`, signup, and `/api/matches/demo/scoreboard` after deploy. Free instances may sleep when idle and free database availability/retention varies by provider; no free plan can promise uninterrupted service for 20–30 days. Keep the service and database within their current free quotas, check provider expiry/backup rules, and use an external uptime monitor only if allowed by the provider.

## API surface

Required routes are retained: `GET /api/health`, auth signup/login, match list/balls, `GET /ws`, predictions, leaderboard, chat, ask, and admin-only simulate. Additional UI routes used: scoreboard, chat history, prediction next/mine, and `/ws/events`. See [ARCHITECTURE.md](ARCHITECTURE.md).

## Tests and feature limits

Verification on 2026-12-27: `mvn test` passed (249 tests, zero failures) on the available Java 24 runtime with Maven compiler `--release 21`; `npm test` passed (4 tests); `npm run build` passed. A local H2 smoke check verified health, demo match/scoreboard, signup, login, Ask the Match, chat history and prediction creation. The Docker image, Render PostgreSQL, Gemini provider, Redis multi-instance relay, and real browser push delivery still need their external runtime/configuration to be verified. The summary panel loads `GET /api/matches/{id}/innings/{round}/{innings}/summary` and shows three scorecard-derived highlights. Background wicket push uses persisted browser subscriptions and VAPID. Generate a fresh pair privately with `npx --yes web-push generate-vapid-keys`, save both keys and `VAPID_SUBJECT` in Render Environment, sign in on the site, select **Wicket alerts**, and allow browser permission. `GET /api/push/vapid` returns the public key; authenticated `POST /api/push/subscriptions` registers the endpoint and encryption keys; wicket balls trigger delivery. Authenticated `DELETE /api/push/subscriptions` removes a subscription. Redis behavior still needs a provisioned service and a live multi-instance test; push delivery needs your VAPID values and a real browser subscription to validate end to end.

For plain-language local setup, feature checks, GitHub safety, Render deployment, and troubleshooting, follow [WALKTHROUGH.txt](WALKTHROUGH.txt). For package responsibilities and request flows, see [ARCHITECTURE.md](ARCHITECTURE.md).

## AI usage log

AI assistance was used to inspect the repository, identify missing documentation/frontend work, and draft implementation and documentation. The project owner must review, run, understand, and accurately explain every change before claiming authorship. Do not claim the work was completed without AI assistance.

## Three-line submission summary

Krikbuzz Live streams a sequenced demo cricket match with reconnect replay and a scorecard that updates from stored deliveries.
Fans can sign in, predict the next over, chat, check the leaderboard, and ask questions answered from match data.
The responsive match centre includes optional Gemini commentary, offline shell support, voice questions, and opt-in wicket alerts.
