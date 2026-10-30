# Sharaf deployment starter

This starter runs a Scala Native Sharaf app behind stock Caddy and VoidAuth.
Caddy terminates local HTTPS and performs ForwardAuth; the app port is private.

## Run locally

Requires Docker Compose and OpenSSL:

```sh
./voidauth/init.sh
docker compose up --build -d
```

Open **https://localhost:9443** and accept the local certificate warning. The
homepage and assets are public. Mailpit is available at **http://localhost:8025**.

VoidAuth uses `https://localhost:9443/` as its default post-login, verification,
and reset redirect.

For this demo, run the explicit setup helper after starting the stack. It resets
only `auth_admin` to the fixed password `Demo-Admin-Password-42!`, idempotently
creates the all-user ProxyAuth rule `localhost:9443/*`, and checks protected
`/me` access through Caddy:

```sh
scala-cli run voidauth/DemoSetup.scala
```

It is not run at startup and does not change other accounts. Use a unique
password instead for any non-demo deployment.

Use **Create an account** on the public homepage. VoidAuth sends the verification
message to Mailpit; opening its link activates the account immediately. **Log in**
then exposes `/me`. VoidAuth also owns password reset, sessions, and logout.

## Persistence and boundaries

- `voidauth/data/`: VoidAuth SQLite database, including users and sessions.
- `voidauth/config/`: VoidAuth uploads and branding.
- `voidauth/data/mailpit/`: local captured email.
- `caddy/data/` and `caddy/config/`: Caddy certificates and runtime state.
- `.env`: generated VoidAuth storage key; keep it private.

The app has no host port. Caddy removes client-supplied identity headers and
copies only VoidAuth's verified `Remote-User`, `Remote-Name`, `Remote-Email`, and
optional `Remote-Groups` headers to protected app requests. Google login and
Dockge are intentionally deferred; no unsupported provider configuration is
included.

For production, use a public `APP_URL`, real SMTP, trusted TLS, and a narrowly
scoped ProxyAuth domain. Do not expose VoidAuth or the app directly.

## Checks

```sh
docker compose config
(cd app && deder exec -t compile -m app)
(cd app && deder exec -t nativeLink -m app)
(cd app && deder tool playwright -- install chromium)
(cd app && deder exec -t run -m app-test)
```

The browser check uses isolated ports and data under `data/registration-smoke-*`.
