# Release 1.28.0 — production rollout runbook

> **Doc type:** Operator runbook for **one** release, the release that drops the per-ship production
> status of the hangar import (REQ-HANGAR-015, ADR-0420 decision 6, `V463`). It holds two steps:
> the read-only query of the concept-ship override candidates, and the deploy.
>
> The version number assumes *Release · Prepare* runs with `1.28.0`; rename the file and its links
> if it does not. **Historical once the release is live**: move it to `docs/archive/` then, with a
> row in [`archive/README.md`](archive/README.md), and let [`deployment.md`](deployment.md) stay
> the living truth.
>
> The confirmation of the loaner matrix texts and the concept-ship overrides are steps of
> [Roll out loaners and announce the exchange contract](https://github.com/krt-profit/basetool/issues/3730),
> not of this runbook.
>
> **Step 1 only reads.** Step 2 is the ordinary promotion; every write to the host in it waits for
> @greluc's explicit yes, in chat, to that exact command (AGENTS.md → *Production host access*).
> Nothing here is approval.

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

Promote the release as usual ([`deployment.md` → Promoting to production](deployment.md#promoting-to-production)),
including the host-script check before it. Check (read-only):

- `deploy.log` ends with `deploy successful`;
- the backend log names the applied migrations up to and including `V463`;
- „Meine Schiffe" shows a concept ship with its type's chip „Konzeptschiff" and no status of its own.

**Rollback.** `V463` drops a column, so a rollback to a version that maps it fails at startup. The
forward fix is the one in the migration README's
[single-phase exception for V463](../backend/src/main/resources/db/migration/README.md#destructive-operations-drop-table--drop-column).
