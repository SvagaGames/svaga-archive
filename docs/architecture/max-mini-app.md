# Svaga Archive — MAX Mini App integration

Status: architecture foundation; implementation is gated on locating the source repository for the production Svaga Archive API.

## Product decision

MAX is a third embedded client for the existing Svaga Archive service, alongside Web and Telegram. It must reuse the existing catalog, account system, library, achievements, and progress. Do not fork the application or create a separate MAX-only user library.

The MAX bot already exists and its access token is already held by the project owner. Never request that token in chat, commit it, put it in a URL, or expose it to browser JavaScript. Keep it in the server's secret environment.

## Target architecture

- Shared Web application and existing API remain the source of truth.
- Add a dedicated MAX entry page (for example `docs/app/max.html`) and a small MAX platform adapter.
- Load MAX Bridge from `https://st.max.ru/js/max-web-app.js`; access the bridge through `window.WebApp`.
- Reuse the same screens and API client as Web/Telegram.
- Keep Telegram and MAX platform adapters separate; Telegram-specific SDK calls must not run in MAX.
- Use MAX deep links in the form `https://max.ru/<botName>?startapp=<payload>` only after the actual bot username and configured Mini App URL are confirmed.
- The MAX partner console binds a Mini App URL to an existing bot. A static HTTPS URL can be updated by deploying new frontend assets.

## Authentication and account safety

MAX authentication must be implemented and validated by the backend before enabling automatic sign-in.

1. Frontend sends the raw `window.WebApp.initData` string to the backend over HTTPS.
2. Backend validates the MAX signature using the documented two-stage HMAC-SHA256 procedure and the bot token held only in server secrets. Reject invalid signatures, malformed fields, stale `auth_date` values, and replay attempts according to the server's session policy.
3. Backend derives the MAX platform user identifier only from the verified payload. Never trust `initDataUnsafe` as authentication evidence.
4. If the verified MAX identity is already linked to a Svaga ID, issue the same access/refresh session shape used by existing sign-in methods.
5. If it is not linked, return an explicit unlinked state. Let the user sign into an existing Svaga ID and explicitly link MAX, or create a new Svaga ID only after clear user confirmation. Do not silently merge accounts by display name, phone number, or unverified profile data.
6. Store platform identity with a unique provider + provider-user-id constraint. Linking/unlinking must require an authenticated Svaga session and follow existing identity-management protections.

Proposed API contract (not yet implemented; confirm naming and conventions against the actual API source before coding):

- `POST /v1/auth/max` with `{ "initData": "<raw initData>", "create": false }`.
- Linked identity: response `{ "status": "ok", "accessToken": "...", "refreshToken": "...", "user": { "id": ... } }`, matching existing Telegram sign-in response.
- Unlinked identity: response `{ "status": "unlinked", "name": "..." }`.
- A separate authenticated link-start/confirm flow must be designed with the existing identity-link routes; do not accept a client-supplied MAX user ID as proof of identity.

## Bot responsibilities

The bot is the entry point and notification channel, not a second application backend.

Initial scope:
- Welcome/help and a prominent Mini App launch button.
- Help/support and links to Svaga Archive information.
- Opt-in notifications for selected product events (for example important updates and user-requested reminders), with an unsubscribe control.
- No unsolicited broadcast campaigns.
- Bot API requests use `https://platform-api2.max.ru` and the `Authorization: <access_token>` header. Never put the token in query parameters.
- Implement webhook or polling only after checking the current production server topology and MAX's current transport requirements. Do not change Nginx or public ports as part of this frontend PR.

## Frontend integration checklist

- Add `max.html` with a restrictive CSP that explicitly permits only the MAX Bridge script origin and the existing API origin.
- Add a MAX platform adapter for ready/expand, theme, back navigation, external links, haptics, and start parameters where supported.
- Refactor only the shared platform seam needed by `app.js`; preserve Telegram behavior.
- Add a dedicated `maxSignIn(initData, create)` API method only after the backend route exists.
- Identify client requests with an explicit MAX client marker, without sending secrets.
- Add unit tests for platform detection, empty/malformed initData handling, start-parameter parsing, and preventing Telegram APIs from running in MAX.
- Add MAX to the client parity matrix only for features actually tested in MAX.

## Deployment and acceptance

1. Confirm the production API source repository and its deployment procedure.
2. Implement and test server-side MAX signature validation and account linking.
3. Deploy the backend compatibly before enabling the MAX frontend sign-in path.
4. Deploy the static frontend through the existing GitHub Pages workflow.
5. In MAX partner settings, attach the static HTTPS URL to the existing bot.
6. Test fresh account creation, existing linked account, unlinked account linking, invalid signature, expired initData, session refresh/logout, catalog, library writes, and notification opt-in/out.
7. Confirm no existing Telegram or Web sign-in regressions.

## Current blockers and safety boundaries

- The linked GitHub account exposes `SvagaGames/svaga-archive` but no identifiable production API source repository. The production API is running on the owner's server; this repository contains only the client.
- Therefore this PR intentionally does not invent or deploy a backend route, alter the production server, database, Nginx, DNS, certificates, bot webhook, or token.
- The existing MAX bot and token are acknowledged as already provisioned by the owner. No token is needed in this repository or in chat.
- This document is a technical foundation, not a claim that the MAX Mini App is already functional or published.
