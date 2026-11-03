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

## Run locally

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

## Deploy on a VPS

Install Docker Engine with the Compose plugin, Git, and OpenSSL on the VPS.
Run `./init.sh`, then configure real SMTP and `EMAIL_VERIFICATION=true` in
`.env`, using `.env.example` as a guide.
Set `APP_DOMAIN=example.com` in `.env`, using your domain, and point its DNS
records at the VPS public IP. Keep those records updated if the IP changes.
Any AAAA record must also point to the VPS's reachable IPv6 address.
Allow inbound HTTP and HTTPS in both the VPS firewall and provider firewall.
Only Caddy publishes ports; keep app port 8080 and VoidAuth port 3000 private.

The command below compiles the Scala Native app on the VPS. A build on a 1 GB
VPS was killed with exit code 137, consistent with running out of memory.
2 GB is not yet verified; swap may help but can make builds slow. Build memory
requirements are separate from the running containers' memory requirements.

```sh
./init.sh
docker compose up --build -d --remove-orphans
```

For routine deployments, build the app image in CI and push it to a container
registry, then only pull and run images on the VPS:

1. In CI, authenticate to your registry, build `app/Dockerfile` with context `app/`,
   and push the image with a unique commit tag. Match the VPS CPU architecture.
2. In the VPS copy of `compose.yaml`, replace the app's `build:` block with
   `image: ghcr.io/OWNER/sharaf-app:COMMIT`, using your published image reference.
   Keep the app's private network and the other services unchanged.
3. Authenticate on the VPS with `docker login ghcr.io` if the image is private,
   run `./init.sh` on the first deployment, then deploy:

   ```sh
   docker compose pull
   docker compose up -d --no-build --remove-orphans
   ```

The VPS needs the Compose file, `caddy/`, `init.sh`, and
`.env.example`; app sources and build tools stay in CI. Preserve the
VPS's `.env` and data directories across updates. This repository does not yet
include a CI publishing workflow.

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

## Persistence and production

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
