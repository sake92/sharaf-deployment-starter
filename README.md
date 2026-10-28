# Sharaf deployment starter

Scala Native + Sharaf/http4s behind Caddy Security: HTTPS, form login, optional Google login.

## Run locally

Requires Docker Compose and OpenSSL. From the repo root:

```sh
./scripts/init.sh
docker compose up --build -d
```

Open **https://localhost:9443** and accept the local certificate warning for this
trial. Sign in with **demo / demo-password**. The initial build takes several minutes.
Use `/me` for forwarded identity, `/auth/profile/` for account settings, and
`/auth/logout` to sign out. Change the demo password in account settings.

For trusted local HTTPS, import `data/caddy/pki/authorities/local/root.crt` into
your browser/OS certificate authorities. Remove that trust entry when finished.
Only the proxy exposes a host port, bound to loopback.

## Enable Google

Create a Google OAuth **Web application** client and configure its consent screen.
Register this exact redirect URI:

```text
https://localhost:9443/auth/oauth2/google/authorization-code-callback
```

Put the full client ID and secret in `.env`, add your account as a test user if
the consent screen requires it, then enable the provider:

```sh
cp caddy/identities/google.caddy.example caddy/identities/google.caddy
docker compose down
docker compose up -d
```

Google users receive ordinary app access, never administrator access. Google SSO
may remain active after local logout. Google login needs your credentials to test.

## Data and maintenance

- `data/authcrunch/users.json`: local users and attached external identities; JSON, not SQLite.
- `data/authcrunch/runtime/`: plugin-managed session snapshots; one active proxy owns this directory.
- `data/caddy/`: certificates and private keys. `config/`: Caddy runtime config storage.
- `.env`: signing key, initial password hash, Google credentials. Keep it and `data/` private.

Bind mounts survive `docker compose down`, including `down -v`. Back up data and
secrets together. Controlled stop/start preserves compatible sessions; changing
security configuration can invalidate them. No public registration, email recovery,
admin API, or app-specific permissions are enabled in this starter.

```sh
docker compose logs --tail=60 proxy app
docker compose down
```

For production, replace localhost/callback/redirect settings together, use public
TLS, review who can log in, and replace the demo credentials before exposing it.
See [Caddy Security](https://github.com/greenpau/caddy-security) for auth features.
