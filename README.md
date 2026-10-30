# Sharaf deployment starter

Sharaf server compiled to native code, behind [Caddy](https://caddyserver.com/) reverse proxy.

Caddy provides free SSL/TLS.  
It makes it very easy to configure multiple domains, subdomains etc.  

[Caddy Security](https://github.com/greenpau/caddy-security) plugin handles the authentication for us.  
No need to set up login form, password resetting, session handling or social login...  
It does all of that for us for free! :tada:  
We only need to read the HTTP headers it sends us.


## Run locally

Requires Docker Compose and OpenSSL. From the repo root:

```sh
./scripts/init.sh
docker compose up --build -d
```

The initial build takes few minutes.

Open **https://localhost:9443** and accept the local certificate warning.  
The homepage is public, log in with **demo / demo-password**.  

Use `/me` for forwarded identity, `/auth/profile/` for account settings, and
`/auth/logout` to sign out.  
Change the demo password in account settings.

> Optional: For trusted local HTTPS, import `data/caddy/pki/authorities/local/root.crt` into
your browser/OS certificate authorities. Remove that trust entry when finished.
The app has no host port. The proxy and local inbox bind only to loopback.

## Register a user

Follow **Register** on the login page. Open the confirmation email in the
local inbox at **http://localhost:8025**, follow its link, and enter its code.
Mailpit captures trial emails locally; it does not deliver them to real mailboxes.

Approve the confirmed username with Deder (JDK 21+) while the proxy is stopped:

```sh
docker compose stop proxy
deder exec -t run -m app-tools -- USERNAME
docker compose up -d proxy
```

The new user can now log in. Approval grants ordinary app access and refuses to
replace an existing username or email. Keep the proxy stopped until approval finishes.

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
- `data/authcrunch/registrations.json`: email-confirmed registrations awaiting approval.
- `data/mailpit/`: captured trial emails, including confirmation links and codes.
- `data/authcrunch/runtime/`: plugin-managed session snapshots; one active proxy owns this directory.
- `data/caddy/`: certificates and private keys. `config/`: Caddy runtime config storage.
- `.env`: signing key, initial password hash, Google credentials. Keep it and `data/` private.

Bind mounts survive `docker compose down`, including `down -v`. Back up data and
secrets together. Controlled stop/start preserves compatible sessions; changing
security configuration can invalidate them. Unconfirmed registration codes expire
after an hour and are lost on proxy restart. Email recovery, the admin API, and
app-specific permissions are not enabled.

```sh
docker compose logs --tail=60 proxy app
docker compose down
```

For production, replace localhost/callback/redirect settings together, use public
TLS, review who can log in, and replace the demo credentials before exposing it.
Replace the local Mailpit provider with real SMTP for production registration.
See [Caddy Security](https://github.com/greenpau/caddy-security) for auth features.

## Check changes

After building both images, run the approval tests and isolated browser smoke test
(Deder, JDK 21+, and Docker required):

```sh
deder exec -t test -m app-test
deder tool playwright -- install chromium
deder exec -t run -m app-test
```

The smoke test owns a separate Compose project on ports 19443/18025, stops its
containers on exit, and keeps trial data and screenshots under `data/registration-smoke-*`.
