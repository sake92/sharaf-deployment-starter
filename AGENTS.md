# Agent instructions

- Stack: Scala 3 / Scala Native, Sharaf/http4s, Docker Compose, Caddy Security.
- `Main.scala` declares app dependencies; Dockerfiles pin build tools and proxy versions.
- Keep authentication at the proxy and app permissions in Sharaf.
- Never publish the app container's port: forwarded identity headers require a private backend.
- Keep form login working without Google credentials; Google is opt-in via its provider file.
- Preserve file-backed users and session state; do not overwrite changed passwords during startup.
- Never commit `.env`, `data/`, `config/`, credentials, or tokens.
- Keep README.md and these instructions small; setup commands belong in README.md.

| Task | Command |
| --- | --- |
| Initialize | `./scripts/init.sh` |
| Build/start | `docker compose up --build -d` |
| Compile app | `scala compile Main.scala --native --server=false` |
| Stop | `docker compose down` |

- Validate login, denied access, forged headers, logout, and restart persistence after auth changes.
- Report local form-login proof separately from live Google login and browser checks.
