# Agent instructions

- Stack: Scala 3 / Scala Native, Sharaf/http4s, Docker Compose, Caddy Security.
- `deder.pkl` declares dependencies and native build settings; Dockerfiles pin build tools and proxy versions.
- Keep app sources in `app/src` and embedded HTML/assets in `app/resources/public`.
- Keep local verification tools and tests in ignored `_tests/`.
- Use Scala for CLI tools and tests; keep browser JavaScript limited to browser behavior.
- Keep authentication at the proxy and app permissions in Sharaf.
- Never publish the app container's port: forwarded identity headers require a private backend.
- Keep form login working without Google credentials; Google is opt-in via its provider file.
- Use one SQLite account store and one login form; email confirmation activates new accounts immediately.
- Preserve file-backed users and session state; do not overwrite changed passwords during startup.
- Never commit `.env`, `data/`, `config/`, credentials, or tokens.
- Keep README.md and these instructions small; setup commands belong in README.md.

| Task | Command |
| --- | --- |
| Initialize | `./voidauth/init.sh` |
| Build/start | `docker compose up --build -d` |
| Compile app | `(cd app && deder exec -t compile -m app)` |
| Link native app | `(cd app && deder exec -t nativeLink -m app)` |
| Local browser smoke test (if present) | `(cd _tests && deder exec -t run -m app-test)` |
| Stop | `docker compose down` |

- Validate login, denied access, forged headers, logout, and restart persistence after auth changes.
- Report local form-login proof separately from live Google login and browser checks.
