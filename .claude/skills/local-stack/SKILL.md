---
name: local-stack
description: Start, configure or tear down the Profit Basetool local Docker Compose stack (dev, prod-equivalent, or the isolated test stack with throwaway credentials). Use when running the app locally, bringing up Postgres/Keycloak/Redis dependencies, looking up host ports, or setting up the test stack to verify a change.
---

# Local stack

For signed-in UI verification use the [seeded preview stack](../../../docs/agents/ui-preview.md).
For local development, supply dedicated development credentials to the Compose profile:

```bash
docker compose --profile dev up -d db-backend-dev db-keycloak-dev keycloak-dev redis-session-dev redis-shared-dev   # deps only, run apps locally
docker compose --profile dev up -d                                                          # full dev stack with host port exposure
docker compose --profile prod up -d                                                         # prod-equivalent stack behind the nginx edge (configure dedicated local credentials)
docker compose --env-file .env.test -f docker-compose.yml -f docker-compose.test.yml \
    --profile dev up -d                                                                     # isolated test stack with throwaway credentials
```

Keycloak runs the project's private `basetool-keycloak` image (ADR-0443); without a GHCR login,
add `-f docker-compose.build.yml` and `--build` even for the deps-only command, which builds it
from `docker/keycloak-server/Dockerfile`.

Further overrides, layered on top in this order when needed: `docker-compose.build.yml` (build the
images from this checkout, tag `:local`, instead of pulling `:stable`), `docker-compose.e2e.yml`
(project-scoped volumes, what `:frontend:e2eTest` uses — it runs under its own per-checkout image tag and compose project, and checks the served build is this checkout's; it also builds the sandbox Keycloak image with the SPI and the login theme, mounts the generated E2E realm over its realm and starts `ingest-dev`, ADR-0225; only one E2E stack per machine because the ports are fixed) and `docker-compose.localtest.yml` (append
**last**: republishes Keycloak for a manual host browser and switches the UEX / SC-wiki syncs off so
seeded data stays put). For a signed-in host browser, the managed preview adds `docker-compose.preview.yml` with loopback-only Keycloak.

Production does **not** run Compose: it runs rootless Podman + Quadlet units generated from these
files (`scripts/generate-quadlet.py` → `quadlet/`). A change to a service in `docker-compose*.yml`
therefore needs the units regenerated in the same change (`python3 scripts/generate-quadlet.py`;
the `quadlet-drift` check in `repo-lint.yml` runs `--check`).

Host ports (dev profile only, bound to `127.0.0.1`): backend `11261`, frontend `18081`, ingest `11262`, Keycloak `18080`, backend DB `15432`, Keycloak DB `15433`, shared Redis `6379`, session store `6380` (ADR-0388). A `.env` at repo root is required for the regular dev/prod profiles (see README for keys). The manual test stack reads `.env.test` and a synthetic `realm-export.json`; its TLS material is the **committed** throwaway per-service keystores under `docker/test-tls/` (password `basetool-test`, ADR-0139), bound by a hardcoded path — nothing to generate. See the README's *Running the local test stack* section for setup, and never substitute production artifacts for those.

The backend always serves HTTPS (`server.ssl.enabled: true`, key alias `basetool`); the frontend reaches it at `https://backend:11261` by default (`BACKEND_URL`), so a frontend run from Gradle against a backend run from Gradle needs `BACKEND_URL=https://localhost:11261`. There is no Swagger UI — the backend's OpenAPI document is served at `https://localhost:11261/v3/api-docs` in the `dev`/`test` profiles only (disabled in `prod`), and the committed `backend/src/main/resources/api/openapi.json` is its API-documentation artifact. The ingest gateway has no generated document; its exchange contract `ingest/src/main/resources/api/exchange-v1.openapi.json` is served at `https://localhost:11262/exchange/v1/openapi.json` in every profile.


## Credentials

**Never use production / real credentials in a local stack** — this is the hard rule from the
root `AGENTS.md` Testing section. Always source `.env.test` (never `.env`), point Docker Compose
at `--env-file .env.test`, and tear the stack down with `down --volumes` after the verification.

The dev-profile Postgres/Redis data lives in project-prefixed **named volumes**, so choose a distinct Compose project name per worktree (`-p`) and use it again for `down --volumes`. A stack that fails with
`password authentication failed` is running against a data directory some earlier run initialised
with different credentials — tear it down with `--volumes` rather than editing `.env.test` to match.
A kept backend database whose storage places came from the UEX sync and that never saw a P4K catalogue
stops at migration `V562`, because its places have no starmap object: recreate it with
`down --volumes`, or see the
[1.31.0 runbook](../../../docs/RELEASE_1.31.0_PRODUCTION_RUNBOOK.md#5-a-development-or-sandbox-database).
The `*-dev` services also run the **`dev`** Spring profile, which is load-bearing: under `prod` they
would serve Actuator on an internal-only management port while the image's `HEALTHCHECK` keeps
probing the app port, so the container answers 404 to its own probe and stays `unhealthy` forever
(ADR-0090/ADR-0134).
