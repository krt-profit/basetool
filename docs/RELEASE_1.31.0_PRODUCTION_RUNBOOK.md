# Release 1.31.0 — production rollout runbook

> **Doc type:** Operator runbook for **one** release, 1.31.0.
> It collects, in order, what a host on 1.30.4 needs beyond the ordinary promotion. The testing host
> goes first, production after it. The procedures themselves stay in
> [`deployment.md`](deployment.md); this file names their order and what this release expects of them.
>
> **Historical once the release is live**: move it to `docs/archive/` then, with a row in
> [`archive/README.md`](archive/README.md), and let [`deployment.md`](deployment.md) stay the living
> truth.
>
> Every write to a host waits for @greluc's explicit yes, in chat, to that exact command
> ([production host access](agents/production-host-access.md)). Nothing here is approval.

Shell conventions (`cd /`, `${UCTL}`, `${UPOD}`) are the ones in
[`deployment.md` → Shell conventions](deployment.md#shell-conventions-used-below).

**1.31.0 has no software rollback.** `V562` rewrites ids that 1.30.4 reads differently and drops
columns it needs. After `V562` ran, the way back to 1.30.4 is the backup of step 3 in section 2, and
nothing else.

## What 1.31.0 needs beyond the promotion

| Step | Brought by | Where, when |
|---|---|---|
| The storage-place check finds nothing that stops `V562` | REQ-P4K-115 | each host, days before the promotion and again right before it |
| No UEX sync, P4K APPLY or starmap edit between the last check and the update | REQ-P4K-115 | each host, from the last check until 1.31.0 serves |
| A fresh backup directly before the update, its restore checked | this runbook, section 4 | each host, right before its promotion |

## 1. The storage-place check

`V562` gives a storage place and its starmap object one id (ADR-0480). It stops, and the backend does
not start, when the data does not allow that. `scripts/storage-place-id-precheck.sql` reports those
states on the schema of 1.30.4. It is one read-only transaction with a statement limit of 10 seconds
and a lock limit of 2 seconds, and prints ids and counts, no names. From the workstation:

```sh
git show v1.31.0:scripts/storage-place-id-precheck.sql | ssh <host> 'cat > /tmp/storage-place-id-precheck.sql'
ssh -t <host> 'sudo -v && cd / && sudo -u basetool podman exec -i db-backend sh -c "psql -X -qAt -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -f -" < /tmp/storage-place-id-precheck.sql; rm -f /tmp/storage-place-id-precheck.sql'
```

Each finding prints `<finding>|count=<n>` and then one line per row, at most 100. **Findings 1 to 6
and `8_unfit_foreign_key` must read `count=0`, and `8_foreign_keys` must read `count=14`.** The output
ends with `10_old_transaction`; a script that ends earlier, or with `ERROR`, is no result.

| Finding | What it means | How to resolve it on 1.30.4 |
|---|---|---|
| `1_place_without_object` | a place has no starmap object, neither by itself nor through its city or station; `V562` stops | link its city or station on `/admin/starmap`; a place without either is emptied and deleted |
| `2_place_reference_only` | a place is marked `reference_only`; `V562` stops | move what still names it to the right place, then delete it |
| `3_places_share_object` | two places stand for one object; `V562` stops | move the stock, ships and orders of one to the other, then delete the empty one |
| `4_place_guid_differs` | the exchange serves another GUID for the place than its object has; `V562` stops | resolve finding 6 of the same place |
| `5_place_id_is_object_id` | the place's id is already the id of an object; `V562` stops | create a new place on the right object, move everything to it, delete the old one |
| `6_station_links_elsewhere` | the place's own object is not the one its city or station links to; `V562` runs and keeps the place's own object | decide which object is right, and set the link of the city or station to it on `/admin/starmap`; if the city's object is right, move the place as for finding 5 |
| `7_station_not_referenced` | a city or station links to a place's object, and no place references it | nothing; 1.31.0 gives it to the place at its first UEX sync (REQ-P4K-036) |
| `8_unfit_foreign_key` | a foreign key to `starmap_object` spans several columns or is not validated | stop and ask; the schema is not the one of 1.30.4 |
| `9_rows` | the sizes of the tables `V562` rewrites | nothing |
| `10_old_transaction` | a transaction is open for longer than a minute; `V562` would wait for its locks | wait until it ends, or find its owner by the `pid` |

Resolve a finding in the app, as an admin, never with SQL. Afterwards run the check again.

## 2. Per host, testing first

1. **The early check**: section 1, days ahead, so that a finding leaves time.
2. **Choose the window and hold the writers.** What the check saw stays true only while nothing writes
   storage places, starmap links or starmap objects:
   - **UEX sync.** It runs at every backend start and 24 hours after the end of the previous run, and
     no switch pauses it without a restart, which would start one. Read the last run and take a
     window that ends well before the next one:

     ```sh
     ${UPOD} logs --since 25h backend 2>&1 | grep 'Running scheduled task to update UEX data'
     ```

     Do not restart the backend inside the window.
   - **P4K APPLY.** Nobody applies a P4K catalogue from here on. `/admin/p4k-import` shows no running import.
   - **Admin edits.** Nobody edits `/admin/starmap` or the storage places.
3. **The restore point**: take a fresh backup with the host's current backup procedure, and note its
   time. Go on only when all of this is true:
   - The snapshot is younger than the start of the pause of step 2, so it holds the last state.
   - It holds the backend database.
   - A restore of this snapshot has been checked: the database came back complete in a place that is
     not the live one. A backup that only reported success is no proof.
   - Taking it did not restart the backend, because a start runs a UEX sync.
4. **The last check**: section 1 again. It must be clean. If the backend restarted or anything of
   step 2 ran since the backup, repeat steps 3 and 4.
5. **Promote**, directly after the check: testing with
   `gh workflow run promote-testing.yml -f version=1.31.0`; production with
   `gh workflow run promote.yml -f version=1.31.0` and the approval on the `production` environment.
   When the `host-scripts` job stops the run, follow
   [Before a promotion: the host scripts](deployment.md#before-a-promotion-the-host-scripts) first,
   and repeat steps 3 and 4 before the next dispatch.

## 3. After the deploy, per host

All read-only, except the last point, which an admin does in the app.

- **The migration step.** `journalctl CONTAINER_NAME=backend-migrate` ends with
  `The migration step applied … migration(s)`, and `${UCTL} status backend-migrate.service` shows
  `inactive (dead)` with `status=0/SUCCESS`.
- **Every place has its object.** On `db-backend`, in a `READ ONLY` transaction, this counts `0`; the
  number of places is the one `9_rows|location` showed before:

  ```sql
  SELECT count(*) FROM location l LEFT JOIN starmap_object o ON o.id = l.id WHERE o.id IS NULL;
  ```

- **The first UEX sync** ran after the start, and the log holds no
  `Storage-place reference reconciliation failed`.
- **The app.** A member's ships and stock name the places they named before, and the refinery-order
  form offers the same refineries. An admin opens `/admin/starmap`: the storage places, the proposals
  and the waiting stations load. P4K APPLY and admin edits are free again.

## 4. Recovery

Establish first, read-only: the run's verdict in `/var/log/basetool/deploy.log`, the end of
`journalctl CONTAINER_NAME=backend-migrate`, and the newest row of `flyway_schema_history` with any
row that is not `success`.

- **Failed before any migration of 1.31.0**: the automatic rollback restores 1.30.4, and it runs. Fix
  the cause, then `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`.
- **`V562` stopped.** The log names the state and the ids, and points here. `V562` runs in one
  transaction, so nothing of it is in the database, but the migrations before it are. Expect the
  automatic rollback to fail, since 1.30.4 validates a schema it does not know. The app is down until
  one of these is done; the owner chooses:
  - **Restore** the snapshot of step 3 together with 1.30.4, the way its restore was checked,
    resolve the finding in the app, and start again at section 2. Nothing is lost when no one wrote
    since the snapshot.
  - **Forward fix**: resolve the named rows with SQL that a second person read, in one transaction,
    as an owner-approved write, then `deploy.sh --force`. This is the one case in which SQL replaces
    the app, which does not run.
- **Failed after `V562`**, typically a health check: fix the cause and apply 1.31.0 again with
  `--force`, or release a fix. The restore of step 3 remains, and loses every write since then.

## 5. A development or sandbox database

A database that was filled by a UEX sync and never saw a P4K catalogue has storage places without
objects, so `V562` stops there as well. Such a database holds nothing worth moving: recreate it with
`down --volumes`. To keep it, import a P4K catalogue with 1.30.4 first and resolve what the check
of section 1 still reports. A fresh database, the E2E seed and the sandbox seed are not affected: they
create their own starmap objects.
