> **Archived 2026-12-02.** Doc type: Historical record — frozen, kept as a record and no longer updated. Commands and states below describe the hosts and the code as they were. Testing ran 1.27.4 and then 1.27.5; production went from 1.27.3 straight to **1.27.5** on 2026-12-02, because the promotion gate refused 1.27.4 for CVE-2026-107494 in the base image's OpenSSL. 1.27.5 adds no host step to this runbook.
>
> **Current truth:** [`deployment.md`](../deployment.md). Index of the archive: [`README.md`](README.md).

# Release 1.27.4 — production rollout runbook

> **Doc type:** Operator runbook for **one** release, 1.27.4 (release commit `1c831b620`, PR #3898).
> It collects, in order, what an existing 1.27.3 host needs beyond the ordinary promotion: the
> host scripts, the database logins (ADR-0428, ADR-0429), the realm step for the second factor in
> the token (ADR-0427), the realm key rotation, the checks after the deploy and the recovery paths
> of a release whose migrations rule out a return to 1.27.3. The testing host goes first, production
> after it. The procedures themselves stay in [`deployment.md`](../deployment.md); this file names their
> order and what this release expects of them.
>
> **Historical once the release is live**: move it to `docs/archive/` then, with a row in
> [`archive/README.md`](README.md), and let [`deployment.md`](../deployment.md) stay the living
> truth. The loaner steps after the deploy (matrix texts, concept-ship overrides, the VerseKit
> announcement) belong to
> [Roll out loaners and announce the exchange contract](https://github.com/krt-profit/basetool/issues/3730).
>
> Every write to a host waits for @greluc's explicit yes, in chat, to that exact command
> ([production host access](../agents/production-host-access.md)). Nothing here is approval.

Shell conventions (`cd /`, `${UCTL}`, `${UPOD}`) are the ones in
[`deployment.md` → Shell conventions](../deployment.md#shell-conventions-used-below).

## What 1.27.4 needs beyond the promotion

| Step | Brought by | Where, when |
|---|---|---|
| Host scripts from the tag (`deploy.sh`, `lib/deploy-config.sh`, `lib/container-runtime.sh`) | #3806, #3832, #3834 | both hosts, before the promotion; a host without them refuses the release (`FATAL: HOST SCRIPTS`) |
| Owner roles, backend runtime role, six `basetool.env` variables, a proven login | #3832, #3834 | both hosts, before the promotion; without the variables the deploy refuses |
| Realm: AMR mapper, narrowed callbacks, hardening step 11 | #3830, #3828, #3831 | both hosts, before the promotion; otherwise every admin loses Admin until it runs |
| Basetool Admins and the realm role `Admin` in step | #3820 and #3831 ship together | both hosts, right before the promotion |
| Realm key rotation (both realms publish `CN=iri` in the JWKS) | #3811 | both hosts, day 1 with the realm step, day 2 removes the old keys |
| Concept-ship override candidates before `V463` | #3731 | production; **ran on 2026-12-01** (#3731, #3709's gate) |
| Hangar-Exporter notice posted | #3730, #3700 | before the production promotion |
| A fresh backup as the restore point | this runbook, section 4 | each host, right before its promotion |

The deploy itself runs the 22 migrations `V456`–`V477` in the one-shot `backend-migrate` as the owner
role, re-defines the edge, Keycloak's provider JAR and theme and Grafana's environment, and restarts
`acme` and `alloy` where their configuration changed.

## 1. Gates

- **Override candidates.** The owner ran the read-only query on production on 2026-12-01, before
  `V463`. Keep its result at hand for step 3 of #3730 and out of GitHub. Repeat it only if the result
  is missing **and** the column still exists, as root from `/`, with the database container's own
  `POSTGRES_USER` and `POSTGRES_DB` in place of the placeholders:

  ```sh
  ${UPOD} exec -i db-backend psql -X -v ON_ERROR_STOP=1 -p 15432 -U <POSTGRES_USER> -d <POSTGRES_DB> <<'SQL'
  SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY;
  SELECT t.id AS ship_type_id, t.name AS ship_type, s.production_status, count(*) AS ships
  FROM ship s
  JOIN ship_type t ON t.id = s.ship_type_id
  WHERE t.p4k_uuid IS NOT NULL
    AND s.production_status IN ('IN_CONCEPT', 'IN_PRODUCTION')
  GROUP BY t.id, t.name, s.production_status
  ORDER BY t.name, s.production_status;
  SQL
  ```

  `(0 rows)` is a complete answer. A SQL error ends with a non-zero exit status; after `V463` it is
  `column s.production_status does not exist`, and the saved result stands.
- **Hangar-Exporter notice.** From 1.27.4 on, a ship change set that names a type the member may not
  hold is `rejected / SHIP_TYPE_NOT_HOLDABLE`. Production is promoted once
  [#3700](https://github.com/krt-profit/basetool/issues/3700) links the posted notice, or by the
  owner's explicit decision to go without it.
- **Host scripts.** The role runs from the tag on testing **and** production, and the
  [host scripts comparison](../deployment.md#before-a-promotion-the-host-scripts) is clean on both,
  before `promote.yml` is dispatched with `-f host_scripts_installed=true`.

## 2. Per host, testing first

1. **Host scripts**: [`deployment.md` → Before a promotion: the host scripts](../deployment.md#before-a-promotion-the-host-scripts),
   step 5 from the tag `v1.27.4`, then steps 1–4 until `diff` prints nothing.
2. **Owner roles**: [Service database logins](../deployment.md#service-database-logins) steps 2–6 (a
   fresh backup, the report, the hand-over of both databases, both passwords, the report again). On
   the hosts of 1.27.3 the report shows the role `missing` and every object `pending`, with
   `foreign=0`.
3. **Runtime role**: [Backend runtime login and migration step](../deployment.md#backend-runtime-login-and-migration-step)
   steps 3–5 (report, grant, password). Both reports then read `summary|pending=0|foreign=0` and no
   `password|` line.
4. **`basetool.env`**: `BACKEND_DB_USER`, `BACKEND_DB_PASSWORD`, `KEYCLOAK_DB_USER`,
   `KEYCLOAK_DB_PASSWORD`, `BACKEND_DB_APP_USER` and `BACKEND_DB_APP_PASSWORD`, LF, owner `deploy`,
   the values from the password manager.
5. **A proven login.** A role with a password is not yet a login that works: a value in
   `basetool.env` that differs from the password set in step 2 or 3 fails only inside the deploy.
   Each of the three logins authenticates once, with the password from `basetool.env`, over TCP to
   the container's own address — the image trusts its socket and loopback, so only that address
   asks for the password. As root, per login (the password travels in the environment, never on a
   command line):

   ```sh
   export PGPASSWORD="$(awk -v k=BACKEND_DB_APP_PASSWORD 'index($0, k "=") == 1 { print substr($0, length(k) + 2); exit }' /etc/basetool/basetool.env)"
   ADDR=$(${UPOD} inspect --format '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{"\n"}}{{end}}' db-backend | grep -m 1 .)
   sudo --preserve-env=PGPASSWORD -u basetool podman exec -e PGPASSWORD db-backend \
       psql -X -qAt -h "$ADDR" -p 15432 -U basetool_backend_app -d <POSTGRES_DB> -c 'SELECT current_user'
   unset PGPASSWORD
   ```

   The same for `BACKEND_DB_PASSWORD` / `basetool_backend` and, on `db-keycloak` (`-p 15433`), for
   `KEYCLOAK_DB_PASSWORD` / `basetool_keycloak`. Each prints its role name; `password authentication
   failed` stops the rollout until `basetool.env` and the role agree.
6. **Realm**: [Admin OTP in the access token](../deployment.md#admin-otp-in-the-access-token-amr)
   steps 1–4 with the release's scripts. On a 1.27.3 realm the provisioner's dry run plans the AMR
   mapper **and** the [narrowed callbacks](../deployment.md#narrowing-the-web-logins-callbacks); on the
   testing host also the seed client's `amr-hardcoded-otp`. Step 11 writes a **new** rollback file.
   On production, check the mapper as in
   [Admin needs the second factor in the token](../deployment.md#admin-needs-the-second-factor-in-the-token-adr-0427),
   step 1, before the promotion.
7. **Realm keys, day 1**: in the same session,
   [`keycloak/README.md` → Rotating the realm keys](../keycloak/README.md#runbook--rotating-the-realm-keys)
   steps 1–3. Note the two old providers' ids for day 2.
8. **Admins and markers in step**, read-only, right before the promotion. The marker sync of #3820
   first runs with this release, while #3831 grants Admin only to a token whose login asked for the
   OTP — which the realm asks only of a holder of the realm role `Admin`. Compare the Basetool's
   Admins (`user_roles` joined to `role` with `code = 'ADMIN'` on `db-backend`) with the human
   holders of the realm role `Admin` of realm `basetool` (direct, through groups and composites, on
   `db-keycloak`), and the holders' `otp` credentials, by count of ids in both, in one only, never by
   printing ids. Expected: no admin without the marker, no marker holder who is no admin, every admin
   with an OTP credential. A difference is reconciled first, or the owner accepts that those admins
   lack Admin until the first roster sync after the deploy and their next OTP login.
9. **Restore point**: start `basetool-backup.service` and wait for `backup complete` in
   `/var/log/basetool/backup.log`; note its time.
10. **Promote**: testing with `gh workflow run promote-testing.yml -f version=1.27.4`; production
    with `gh workflow run promote.yml -f version=1.27.4 -f host_scripts_installed=true` and the
    approval on the `production` environment.

## 3. After the deploy, per host

All read-only.

- **The deployer's run.** In `/var/log/basetool/deploy.log`, the run that applied 1.27.4: its
  `target …` digests are those of the promotion's summary, every artifact is `built from 1c831b620…`,
  and it reaches `deploy successful`. Read on after that line: `monitoring stack reconciled` and the
  edge reconcile may still warn after the application succeeded.
  `/var/lib/basetool/deploy/last-deployed.digests` names the same five digests.
- **The migration step.** `journalctl CONTAINER_NAME=backend-migrate` ends with
  `The migration step applied 22 migration(s)` on the first apply (a later run of the step applies 0),
  and `${UCTL} status backend-migrate.service` shows `inactive (dead)` with `status=0/SUCCESS`.
- **Flyway history** on `db-backend`: the newest successful version is `477`, no row has
  `success = false`, and `V456`–`V477` name the owner role in `installed_by`.
- **The serving logins.** The backend logs `The schema holds all … migrations of this release`,
  `The backend's database login owns nothing of its schema.` and
  `The backend's database login is not a superuser.`; `basetool_database_login_superuser` and
  `basetool_database_login_owns_schema` read `0`; `pg_stat_activity` shows the backend as
  `basetool_backend_app` and Keycloak as `basetool_keycloak`, neither a superuser; and
  `python scripts/check-conformance.py --ssh greluc@<host> --sudo --only database-logins-unprivileged`
  passes.
- **The schema's starting state.** `ship.production_status` is gone, and every ship type reads
  `concept_override = AUTOMATIC` and `loaner_matrix_grants = false` until the steps of #3730 change
  them. A concept-ship chip in „Meine Schiffe" is checked only after #3730's first matrix application
  or override, with a member who holds the affected type.
- **The realm.** A real sign-in as an admin with the OTP: the admin menu is there and no
  *Mit zweitem Faktor anmelden* notice shows; signing out lands on the start page; signing in again
  works. On testing before the production promotion, on production after it. The panel
  *Admin role withheld for want of a second factor/hour* stays flat.

**Day 2 of the key rotation**, on both hosts: the README's steps 4–5. Every certificate in the JWKS
then reads `subject=CN=basetool`.

## 4. Recovery

**Before the promotion** nothing of section 2 touches 1.27.3: it keeps logging in as the
superuser, ignores the new variables, and works with the AMR mapper, the narrowed callbacks, step 11
and the new keys. Step 11 rolls back with its rollback file as in
[Admin OTP in the access token](../deployment.md#admin-otp-in-the-access-token-amr).

**A failed deploy** — establish first, read-only: the run's verdict in `deploy.log` (a refusal before
the apply, `health check failed … rolling back`, then `rolled back … successfully` or
`rollback ALSO failed`), the newest applied Flyway version and any failed row, the digests the
containers run and the health of each service.

- **Refused before the apply** (`FATAL: HOST SCRIPTS`, `FATAL: rendering … env.d`, a mixed release):
  nothing changed. Fix the cause; the next tick retries.
- **Failed before any migration** (the newest version is still `455`), typically a migration step
  that could not log in: the automatic rollback restores 1.27.3 with its config tree, and it runs.
  Fix the cause, then `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force` or wait for
  the backoff.
- **Failed after the database advanced** (`456`–`477`): the automatic rollback starts 1.27.3 on a
  schema it cannot run — `V456` renamed stored notification event types that 1.27.3 reads as an
  enum, and with `V463` its `ddl-auto: validate` fails on the missing column — so expect
  `rollback ALSO failed`. The owner chooses between a **forward fix** (fix the cause and apply 1.27.4
  again with `--force`, or a 1.27.5 with the fix), which loses nothing, and a **restore** of the
  database from the restore point of step 9 together with 1.27.3
  ([`backup.md` → Restoring](../backup.md#restoring-disaster-recovery)), which loses every write since
  that backup and needs the owner's approval for exactly that.

The rollback notes of [Service database logins](../deployment.md#service-database-logins),
[Backend runtime login and migration step](../deployment.md#backend-runtime-login-and-migration-step)
and [Admin needs the second factor in the token](../deployment.md#admin-needs-the-second-factor-in-the-token-adr-0427)
offer promoting the previous release; for 1.27.4 that holds only until its first migration ran. The
migration README's
[single-phase exception for V463](../../backend/src/main/resources/db/migration/README.md#destructive-operations-drop-table--drop-column)
brings the column back empty, not its values.
