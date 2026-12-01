# ADR-0428 — Each service logs in to its database as a non-superuser owner role

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-DATA-050, REQ-DATA-016, REQ-OBS-011 ·
  [ADR-0399](0399-a-postgresql-major-moves-by-dump-and-restore-beside-the-old-cluster.md) (major
  upgrade) · [ADR-0189](0189-stateful-containers-run-as-their-own-uid.md) (the database units) ·
  finding 03 of the security analysis of 2026-11-30

## Context

The backend and Keycloak each have their own PostgreSQL instance (`db-backend`, `db-keycloak`) on
their own network. Both services logged in as `POSTGRES_USER` / `KC_POSTGRES_USER`, the role the
official image creates as the cluster's bootstrap **superuser** on first initialisation. A
compromised service could therefore create roles, read every other database of its cluster, change
server settings with `ALTER SYSTEM` and run `COPY … TO PROGRAM`, which is a shell inside the
database container. Flyway runs inside the backend process and Liquibase inside Keycloak, so the
login that serves requests is also the one that changes the schema.

The schema itself needs no superuser: every migration creates ordinary objects, `pg_trgm` and
`btree_gist` are trusted extensions, and V240 already downgrades a refused
`CREATE EXTENSION pg_stat_statements` to a warning.

## Decision

**Each service logs in as its own owner role, `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION
NOBYPASSRLS LOGIN`, that owns its database, the `public` schema and every object in it.** Flyway
and Liquibase keep running in their services, confined to that database. The bootstrap superuser
stays for administration only: container initialisation, `pg_dump`, restore, the major upgrade,
the exporters' `monitoring` role.

- **Logins.** `BACKEND_DB_USER` / `BACKEND_DB_PASSWORD` and `KEYCLOAK_DB_USER` /
  `KEYCLOAK_DB_PASSWORD` in `basetool.env` feed `SPRING_DATASOURCE_*` and `KC_DB_*`, and the
  database containers as `DB_OWNER_USER` / `DB_OWNER_PASSWORD`. They are **required** (`:?`): an
  unset one makes `render-env-d.py` refuse, and `deploy.sh` renders `env.d` before its restart
  window, restores the previous config tree and stops nothing (`deploy.test.sh`,
  *a release whose env.d needs a variable the host .env lacks*). The missing variable is the
  release's rollout gate on an existing host; there is no silent fallback to the superuser.
- **Fresh clusters.** `docker/postgres/initdb/10-service-owner.sql` creates the role from the
  container environment, sets its password through `format('%L')` with
  `pg_stat_statements.track_utility` off, and hands it the database and `public`;
  `20-backend-extensions.sql` creates `pg_trgm`, `btree_gist` and `pg_stat_statements` as the
  superuser for the backend. Both are mounted read-only from the release tree
  (`/opt/basetool/docker/postgres`, delivered by the config bundle) and are idempotent, so a
  recreated database (restore, testing reset, major upgrade) runs them again.
- **Existing clusters.** `scripts/db-owner-migration.sql`, run once per database by the operator as
  the superuser, lists in report mode and transfers in apply mode, in one transaction, every object
  of every non-system schema that a superuser owns — tables, partitions, sequences, views,
  materialized views, routines, types, domains and the rest, the Flyway and Liquibase tables
  included — because `REASSIGN OWNED` refuses the bootstrap superuser. Extension members stay with
  the extension's owner; another role's objects are reported, never moved. The password is set with
  `\password`. A second run changes nothing. A restore keeps `pg_restore --no-owner` as the
  superuser and runs the script afterwards, because `--role` would fail on the extensions' comments.
- **Visibility.** The backend publishes `basetool_database_login_superuser`, read once at startup,
  and `DatabaseLoginSuperuser` fires while it is 1. Keycloak's login is checked by the conformance
  suite's `database-logins-unprivileged`, which reads `pg_stat_activity` in both database
  containers; `postgres_exporter`'s custom queries are deprecated, so the check stays on demand.
- **Next step.** [ADR-0429](0429-the-backend-serves-as-a-dml-only-runtime-role-and-migrates-in-a-one-shot-step.md)
  gives the backend a DML-only runtime role and runs Flyway as a separate one-shot step with the
  owner role; from then on only that step logs in to `db-backend` as the owner role.

## Consequences

- A compromised backend or Keycloak can no longer create roles, read the other database of its
  cluster, change server settings or run programs in the database container. It can still change
  or drop its own schema, which the second step narrows.
- The release that ships this needs operator work on every existing host before it applies: the
  role run for `deploy-config.sh`, the migration, `\password`, the two pairs of variables. Until
  then each deploy tick is refused and the running release stays up.
- The database units mount two more files and their `env.d` files change, so the first deploy
  restarts both databases once.
- Rolling back is pointing `BACKEND_DB_USER` / `KEYCLOAK_DB_USER` at the superuser and redeploying;
  the superuser still reaches every object, and `DatabaseLoginSuperuser` shows the state.
- A restore, the testing reset and a major upgrade end with the owner role owning the objects
  again; the runbooks say how.

## Alternatives considered

- **A DML-only runtime role and a separate migration step now (option C).** The strongest
  separation, but it needs a new deployment unit and changes how every release migrates; split into
  the second step.
- **Keep the superuser, rely on the separate networks.** The networks limit who reaches a database,
  not what a compromised service does with it.
- **Fall back to the superuser while the new variables are unset.** No rollout gate, and a host
  could stay on the superuser unnoticed; the refusal is safe because nothing stops before it.
- **`REASSIGN OWNED BY <superuser>`.** PostgreSQL refuses it for the bootstrap superuser, whose
  system objects it would also move.
- **`pg_restore --role=<owner>`.** Fails on `COMMENT ON EXTENSION` for the extensions the superuser
  created, and the restore would lose the comments or exit with errors.
- **A `postgres_exporter` custom query for both logins.** Continuous and alertable, but
  `--extend.query-path` is deprecated upstream.
