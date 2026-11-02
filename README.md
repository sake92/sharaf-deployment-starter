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

Finish the initial VoidAuth setup:

1. Run `docker compose logs voidauth` and open the initial admin password-reset
   link. Set a unique password for `auth_admin`.
2. Log in at **https://localhost:9443/auth/login** as `auth_admin`.
3. Open **https://localhost:9443/auth/admin/domain** and add the ProxyAuth domain
   `localhost:9443/*`, leaving groups empty to allow all authenticated users.
4. Run `docker compose restart voidauth` to apply the rule.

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

Local builds require sbt, JDK 21, Clang, and the native libraries installed in
`app/Dockerfile`. Docker builds install these automatically.

```sh
docker compose config
(cd app && sbt compile)
(cd app && sbt nativeLink)
```
