# Sharaf deployment starter

Scala Native Sharaf app behind Caddy HTTPS and VoidAuth authentication.

```mermaid
flowchart LR
    Browser -->|HTTPS :9443| Caddy
    Caddy -->|"/auth/* and ForwardAuth"| VoidAuth
    Caddy -->|Verified identity| App[Sharaf app]
    VoidAuth --> SQLite[(Users and sessions)]
    VoidAuth -->|Email| Mailpit
```

The app and VoidAuth are private, behind the Caddy reverse proxy.
App-level permissions belong in Sharaf.

## Run locally

Requires Docker Compose and OpenSSL:

```sh
./voidauth/init.sh
docker compose up --build -d
```

Open **https://localhost:9443** and accept the local certificate warning, then:

1. Run `docker compose logs voidauth` and open the initial admin password-reset
   link. Set a unique password for `auth_admin`.
2. Log in at **https://localhost:9443/auth/login** as `auth_admin`.
3. Open **https://localhost:9443/auth/admin/domain** and add the ProxyAuth domain
   `localhost:9443/*`, leaving groups empty to allow all authenticated users.
4. Run `docker compose restart voidauth` to apply the rule.

Use **Create an account** on the public homepage and open the verification link
in Mailpit at **http://localhost:8025** to activate it. Log in to access `/me`.
VoidAuth handles password resets and logout. Google login is not configured.

## Persistence and production

Preserve `.env` (storage key), `voidauth/data/` (SQLite and Mailpit),
`voidauth/config/` (uploads), and `caddy/{data,config}/` (TLS/runtime state).
Keep these out of version control.

For easy, continuous SQLite backups, see [Litestream](https://litestream.io/).

For production, use a public `APP_URL`, real SMTP, trusted TLS, and a narrowly
scoped ProxyAuth domain.

## Checks

For local builds, install sbt, JDK 21, Clang, and the libraries in `app/Dockerfile`.

```sh
docker compose config
(cd app && sbt compile)
(cd app && sbt nativeLink)
```
