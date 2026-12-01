# ADR-0429 — The backend serves as a DML-only runtime role and migrates in a one-shot step

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-DATA-051, REQ-DATA-050, REQ-OBS-011, REQ-OPS-003 ·
  [ADR-0428](0428-each-service-logs-in-to-its-database-as-a-non-superuser-owner-role.md) (the owner
  roles; this ADR is its "next step") · finding 03 of the security analysis of 2026-11-30

## Context

After ADR-0428 the backend logs in as the owner role of its database. Flyway runs inside the backend
process before Hibernate validates the schema, so the login that serves every request owns every
table and may alter, truncate or drop them. A compromised backend can therefore destroy the schema,
not only the rows its own code writes.

The backend's runtime SQL needs no ownership: a scan of every string literal in `backend/src/main`
and of every function the migrations create finds data statements, `nextval`, the
`pg_advisory_xact_lock` family, `set_config` and `pg_current_snapshot` — all open to any role with
the data privileges — and no `TRUNCATE`, `REFRESH MATERIALIZED VIEW`, DDL, `COPY` or `SET ROLE`.
The schema has no materialized view and no partitioned table.

## Decision

**The serving backend logs in as a runtime role that owns nothing and holds only data privileges;
Flyway runs as a one-shot step with the owner role before every start of the backend.** Keycloak
stays on its owner role: Liquibase runs inside Keycloak at every start, and splitting it is not in
reach of this change.

- **The runtime role.** `BACKEND_DB_APP_USER` / `BACKEND_DB_APP_PASSWORD` (suggested name
  `basetool_backend_app`), `LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS`, no
  member of the owner role. It holds `CONNECT`, `USAGE` on `public`, `SELECT, INSERT, UPDATE,
  DELETE` on the owner's tables and views (`SELECT` on a materialized view), `USAGE, SELECT, UPDATE`
  on its sequences and `EXECUTE` on its routines, and `ALTER DEFAULT PRIVILEGES FOR ROLE <owner> IN
  SCHEMA public` grants the same on every object a later migration creates. `TRUNCATE`,
  `REFERENCES`, `TRIGGER` and `MAINTAIN` are not granted. Both variables are required like ADR-0428's:
  an unset one makes the `env.d` render refuse, and `deploy.sh` stops nothing.
- **Fresh and recreated databases.** `docker/postgres/initdb/30-backend-runtime-role.sql` creates the
  role from `DB_APP_USER` / `DB_APP_PASSWORD` after `10-service-owner.sql`, idempotently, with its
  password set through `format('%L')` while `pg_stat_statements.track_utility` is off. Only
  `db-backend` mounts it.
- **Existing databases.** `scripts/db-runtime-role.sql`, run once per host as the superuser after
  `db-owner-migration.sql`, reports read-only and applies in one transaction: a missing role, wrong
  attributes, a direct membership in the owner role, every missing grant on the owner's objects in
  `public` and the default privileges. Objects the runtime role owns, and an indirect membership,
  are reported as `foreign` and never moved. A restore runs it after the owner migration.
- **The migration step.** The backend image started with the argument `migrate` runs
  `DatabaseMigrationCommand`: a Spring context that holds nothing but `DatabaseMigrationStep`, which
  migrates with `spring.datasource.*` and ends the process. Compose runs it as `backend-migrate`
  (`restart: "no"`, the backend depends on `service_completed_successfully`); Quadlet as
  `backend-migrate.container` with `Type=oneshot`, no `RemainAfterExit` and a 600-second start
  timeout, which `backend.container` `Requires=` and orders `After=`. Every start of the backend —
  a deploy, the runtime-health heal, a reboot, the testing reset — therefore runs it first, and a
  failed migration fails the backend's start. Its environment holds the owner's login and nothing
  else of the backend's; the serving backend's holds no owner credential.
- **The deployer.** `deploy.sh` pins `backend-migrate` to the backend's digest. `container-runtime.sh`
  starts and stops no `Type=oneshot` unit on its own — the start of its requirer runs it, and a stop
  would take the requirer down — and names a failed one before the unit whose start it failed, so the
  health gate reports the migration and rolls the release back like any other failure.
- **The serving backend validates.** `app.database.migration-mode=validate`
  (`APP_DATABASE_MIGRATION_MODE` in the compose template) makes `DatabaseMigrationConfig` run
  Flyway's validation instead of `migrate`: the backend refuses to start on a schema that misses a
  migration of its release and names the step. A newer schema validates (Flyway ignores future
  migrations), so a rollback to the previous release keeps starting. `bootRun` and the test profile
  keep migrating in-process.
- **Visibility.** `basetool_database_login_owns_schema` (`DatabaseLoginOwnershipMetric`) is 1 while
  the backend's login is, or is a member of, the owner of its database, `public` or an object in it,
  and `DatabaseLoginOwnsSchema` fires after 5 minutes. It and ADR-0428's superuser gauge are read
  once, when the application is ready: the image's AOT training run only refreshes the context and
  has no database to read. The conformance check
  `database-logins-unprivileged` also fails when the backend's sessions on `db-backend` belong to an
  owner.

## Consequences

- A compromised backend can no longer alter, truncate or drop its tables, create objects or act as
  the owner. It can still read and change every row, including `flyway_schema_history`; tampering
  with that table can only make the next migration refuse or skip, never run other SQL, because
  Flyway executes the migrations of the image.
- The release that ships this needs operator work on every existing host: the host scripts, the
  runtime role through `db-runtime-role.sql`, `\password`, the two variables. Until then each deploy
  tick is refused and the running release stays up.
- Each start of the backend costs one more short JVM run before it. The migration's own time no
  longer counts against the backend's health budget but against the step's 600 seconds.
- Rolling back is pointing `BACKEND_DB_APP_USER` / `BACKEND_DB_APP_PASSWORD` at the owner role and
  re-applying; `DatabaseLoginOwnsSchema` fires until the login points at the runtime role again.
- Keycloak keeps a login that owns its schema; `database-logins-unprivileged` still requires it to be
  no superuser.

## Alternatives considered

- **A Spring profile that starts the whole backend without its web server and exits after Flyway.**
  It would start every bean, scheduler and Redis connection, need every secret of the serving
  backend, and run startup jobs; the dedicated context needs the data source alone.
- **A separate main class launched with `java -cp`.** It couples the units to the image's file
  layout and loses the AOT cache the image's entry point uses.
- **`RemainAfterExit=yes`.** A restart of the backend would then not run the step again, and the
  testing reset, which only restarts the writers, would start on an empty schema.
- **Starting the step as a stack unit of its own in the deployer.** With no `RemainAfterExit` the
  backend's start runs it again right after, so every deploy would migrate twice inside the restart
  window.
- **`SECURITY DEFINER` functions for privileged statements.** None is needed: the runtime SQL holds
  no statement beyond the data privileges.
- **Only `SELECT` on `flyway_schema_history`.** The default privileges cannot except one table; the
  narrower grant would need an after-migrate callback for a table whose tampering only blocks the
  next migration.
