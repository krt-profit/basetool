# Release 1.27.4 — production rollout runbook

> **Doc type:** Release runbook for the hangar migration (`V463`, REQ-HANGAR-015, ADR-0420 decision 6).
> Follow the prerequisites below on testing first, then on production, before promoting from 1.27.3.
>
> This procedure applies to tag `v1.27.4`. After production promotion and verification, move it
> to [the archive](archive/README.md) and add it to the index. [Deployment](deployment.md) covers
> recurring promotions.
>
> The confirmation of the loaner matrix texts and the concept-ship overrides are steps of
> [Roll out loaners and announce the exchange contract](https://github.com/krt-profit/basetool/issues/3730),
> not of this runbook.
>
> The candidate query is read-only. Each production write needs @greluc's explicit approval in chat
> for that command ([production host access](agents/production-host-access.md)).

Shell conventions (`cd /`, `${UCTL}`, `${UPOD}`) are the ones in
[`deployment.md` → Shell conventions](deployment.md#shell-conventions-used-below).

## 1. Before the deploy: the override candidates

`V463` drops `ship.production_status`, the status the Hangar Extension JSON import stored per ship.
Before it runs, the owner reads which ship types the game files list (they hold a P4K GUID) while
members imported their ships as in concept or in production. Every hit besides the Javelin is a
candidate for the concept-ship override „Konzeptschiff" on `/ship-data`, set in step 3 of the
rollout issue above.

As root, from `/`, in a session that can only read:

```sh
${UPOD} exec -i db-backend sh -c 'psql -q -U "$POSTGRES_USER" -d "$POSTGRES_DB" -p 15432' <<'SQL'
SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY;
SELECT t.id AS ship_type_id,
       t.name AS ship_type,
       s.production_status,
       count(*) AS ships
FROM ship s
JOIN ship_type t ON t.id = s.ship_type_id
WHERE t.p4k_uuid IS NOT NULL
  AND s.production_status IN ('IN_CONCEPT', 'IN_PRODUCTION')
GROUP BY t.id, t.name, s.production_status
ORDER BY t.name, s.production_status;
SQL
```

- The result holds ship types and counts, no member data.
- Keep the hits at hand for the rollout issue; the issue records that the query ran, not its
  result.
- Run it before the promotion: once `V463` has run, the query fails with
  `column s.production_status does not exist`, and the candidates are gone.

## 2. The deploy

Before promotion, [check the host scripts](deployment.md#before-a-promotion-the-host-scripts) and
verify the [service](deployment.md#service-database-logins) and [runtime and migration database logins](deployment.md#backend-runtime-login-and-migration-step).
Complete the [OTP and callback changes](deployment.md#admin-otp-in-the-access-token-amr), verify the admin markers and token,
and start the [realm signing-key rotation](keycloak/README.md#runbook--rotating-the-realm-keys).
Verify a fresh [backup and recovery point](backup.md#restoring-disaster-recovery) before the database advances.
[Promote](deployment.md#promoting-to-production) and check the following read-only signals:

- `deploy.log` ends with `deploy successful`;
- the `backend-migrate` container journal (`journalctl CONTAINER_NAME=backend-migrate`) shows
  successful Flyway migration through `V477`, the last migration in `v1.27.4`;
- „Meine Schiffe" shows a concept ship with its type's chip „Konzeptschiff" and no status of its own.

**Rollback.** `V463` drops a column, so a rollback to a version that maps it fails at startup. The
forward fix is the one in the migration README's
[single-phase exception for V463](../backend/src/main/resources/db/migration/README.md#destructive-operations-drop-table--drop-column).
