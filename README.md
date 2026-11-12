# Sharaf deployment starter

Scala Native Sharaf app behind Caddy HTTPS and VoidAuth authentication.

```mermaid
flowchart LR
    Browser -->|HTTPS| Caddy
    Caddy -->|"/auth/* and ForwardAuth"| VoidAuth
    Caddy -->|Verified identity| App[Sharaf app]
    VoidAuth --> SQLite[(Users and sessions)]
```

The app and VoidAuth are private, behind the Caddy reverse proxy.
App-level permissions belong in Sharaf.

On Linux x86-64, a local Scala Native release-fast build measured 6.1 MiB
for the executable and about 9.7 MiB of idle resident memory for the app process.
Caddy and VoidAuth are separate processes; their memory is not included.

## Run the demo locally

Requires Docker Compose and OpenSSL:

```sh
./init.sh
docker compose --env-file .env --env-file voidauth/dev.env --profile dev up --build -d
```

Open **https://localhost** and accept the local certificate warning. Use the
initial admin setup below with `localhost` in place of `example.com` and
`localhost/*` as the ProxyAuth domain. Mailpit is available at
**http://localhost:8025** for verification and password-reset emails.
Use the same Compose options for restart, logs, and down commands.

## Deploy to production

Build the app image in CI, push it to a container registry, and pull it on the VPS:

1. In CI, authenticate to your registry, build `app/Dockerfile` with context `app/`,
   and push the image with a unique commit tag. Match the VPS CPU architecture.
2. In the deployment copy of `compose.yaml`, replace the app's `build:` block with
   `image: ghcr.io/OWNER/sharaf-app:COMMIT`, using your published image reference.
   Keep the app's private network and the other services unchanged.
3. Copy the Compose file, `caddy/`, `init.sh`, and `.env.example` to the VPS.
   App sources and build tools stay in CI. This repository does not yet include
   a CI publishing workflow.

Install Docker Engine with the Compose plugin and OpenSSL on the VPS.
Run `./init.sh`, then configure real SMTP and `EMAIL_VERIFICATION=true` in
`.env`, using `.env.example` as a guide.
Set `APP_DOMAIN=example.com` in `.env`, using your domain, and point its DNS
records at the VPS public IP. Keep those records updated if the IP changes.
Any AAAA record must also point to the VPS's reachable IPv6 address.
Allow inbound HTTP and HTTPS in both the VPS firewall and provider firewall.
Only Caddy publishes ports; keep app port 8080 and VoidAuth port 3000 private.

Authenticate on the VPS with `docker login ghcr.io` if the image is private,
then deploy:

```sh
docker compose pull
docker compose up -d --no-build --remove-orphans
```

For updates, change the app image reference to the new commit tag and repeat
these commands. Preserve the VPS's `.env` and data directories across updates.

Open **https://example.com**. Caddy obtains and renews a public TLS
certificate automatically; HTTP redirects to HTTPS. Finish the first-time setup:

1. Run `docker compose logs voidauth` and open the initial admin password-reset
   link. Set a unique password for `auth_admin`.
2. Log in at **https://example.com/auth/login** as `auth_admin`.
3. Open **https://example.com/auth/admin/domain** and add the ProxyAuth domain
   `example.com/*`, leaving groups empty to allow all authenticated users.
4. Run `docker compose restart voidauth` to apply the rule.

Use **Create an account** on the homepage and follow the verification email
to activate it, then log in to access `/me`. Google login is not configured.

To use another hostname, set `APP_DOMAIN` in `.env` and add its ProxyAuth domain.
Existing `.env` files are preserved by the initializer. Existing installations
also keep their users and passwords; the initial admin link is only for a fresh database.

## Persistence and operations

Preserve `.env` (storage key), `voidauth/data/` (SQLite),
`voidauth/config/` (uploads), and `caddy/{data,config}/` (TLS/runtime state).
Keep these out of version control.

For easy, continuous SQLite backups, see [Litestream](https://litestream.io/).

For verified registration and password-reset emails, configure the SMTP settings
shown in `.env.example` in your private `.env` before starting. Email
verification is enabled by default. Apply changes with `docker compose up -d`.
To close public registration, set `SIGNUP=false`.

Check startup with `docker compose ps` and `docker compose logs --tail=50 proxy`.
Stop with `docker compose down`; this preserves the bind-mounted state.

## Checks

For local builds, install sbt, JDK 21, Clang, and the libraries in `app/Dockerfile`.

```sh
docker compose config
(cd app && sbt compile)
(cd app && sbt nativeLink)
```
