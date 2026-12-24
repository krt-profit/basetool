# Release 1.31.0 — production rollout runbook

> **Doc type:** Operator runbook for **one** release, 1.31.0, on production.
> It holds the commands and checks that only this release needs. The order of all release steps is
> [#4265](https://github.com/krt-profit/basetool/issues/4265); the procedures themselves stay in
> [`deployment.md`](deployment.md) and [`backup.md`](backup.md).
>
> **Historical once the release is live**: move it to `docs/archive/` then, with a row in
> [`archive/README.md`](archive/README.md), and let [`deployment.md`](deployment.md) stay the living
> truth.
>
> Every write to a host waits for @greluc's explicit yes, in chat, to that exact command
> ([production host access](agents/production-host-access.md)). Nothing here is approval.

Shell conventions (`cd /`, `${UCTL}`, `${UPOD}`) are the ones in
[`deployment.md` → Shell conventions](deployment.md#shell-conventions-used-below). **The owner** below is
@greluc on production, with root there and with the admin role in the app. **An admin** is any holder of
that role in the app.

**1.31.0 has no software rollback.** Its migrations drop and rewrite columns that 1.30.4 reads. Once they
ran, the way back to 1.30.4 is the backup of step 3 in section 2, and nothing else.

**The testing host is not part of this rollout.** Before it runs 1.31.0 it needs the same steps: the key,
the host scripts, a backup and the storage-place check. The `sync-testing` job of the production promotion
moves the `:testing` images forward when they are behind, so a testing host whose deploy timer runs takes
1.31.0 by itself.

## What 1.31.0 needs beyond the promotion

In this order:

| Step | Brought by | Where it is described |
|---|---|---|
| `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` is set in `basetool.env`; the ingest does not start without it | REQ-CATX-014 | [`deployment.md` → pseudonym key](deployment.md#the-public-catalogue-switch-and-its-pseudonym-key) |
| The storage-place check finds nothing, days ahead | REQ-P4K-115 | section 1 |
| The backup changeover is **finished**, with one green backup and one green restore drill of the new scripts | #4518 | [#4265](https://github.com/krt-profit/basetool/issues/4265) section 2, [`backup.md`](backup.md) |
| The host scripts and their companions match the 1.31.0 tag | ADR-0247 | [`deployment.md` → host scripts](deployment.md#before-a-promotion-the-host-scripts) |
| Nothing writes storage places, starmap links or starmap objects from before the backup until 1.31.0 serves | REQ-P4K-115 | section 2, step 2 |
| A fresh backup directly before the update, its restore checked | this runbook | section 2, step 3 |
| The storage-place check finds nothing, again | REQ-P4K-115 | section 2, step 4 |

## 1. The storage-place check

`V562` gives a storage place and its starmap object one id (ADR-0480). It stops, and the backend does
not start, when the data does not allow that. `scripts/storage-place-id-precheck.sql` reports those
states on the schema of 1.30.4. It is one read-only transaction with a statement limit of 10 seconds
and a lock limit of 2 seconds, and prints ids and counts, no names. The owner runs it from the
workstation:

```sh
git show v1.31.0:scripts/storage-place-id-precheck.sql | ssh <host> 'cat > /tmp/storage-place-id-precheck.sql'
ssh -t <host> 'sudo -v && cd / && sudo -u basetool podman exec -i db-backend sh -c "psql -X -qAt -U \$POSTGRES_USER -d \$POSTGRES_DB -p 15432 -f -" < /tmp/storage-place-id-precheck.sql; rm -f /tmp/storage-place-id-precheck.sql'
```

Each finding prints `<finding>|count=<n>` and then one line per row, at most 100. **Findings 1 to 6
and `8_unfit_foreign_key` must read `count=0`, and `8_foreign_keys` must read `count=14`.** The output
ends with `10_old_transaction`; a script that ends earlier, or with `ERROR`, is no result.

| Finding | What it means | What to do on 1.30.4 |
|---|---|---|
| `1_place_without_object` | the city or station of the place links to no starmap object; `V562` stops | [link it](#link-a-city-or-station) to its object |
| `2_place_reference_only` | a place is marked `reference_only`; `V562` stops | [lift the mark](#lift-a-reference_only-mark) |
| `3_places_share_object` | two places stand for one object; `V562` stops | [park one of them](#park-one-of-two-places) |
| `4_place_guid_differs` | the place's own object left the game, and its city or station links to another; `V562` stops. Finding 6 names the same place | [resolve finding 6](#a-city-or-station-links-elsewhere) |
| `5_place_id_is_object_id` | the place's id is already the id of an object; `V562` stops | stop and ask; the app never creates this state and cannot resolve it |
| `6_station_links_elsewhere` | the place's object is not the one its city or station links to; `V562` runs and keeps the place's object | [set the link to the place's object](#a-city-or-station-links-elsewhere) |
| `7_station_not_referenced` | a city or station links to a place's object, and no place references it | nothing; 1.31.0 gives it to the place at its first UEX sync (REQ-P4K-036) |
| `8_unfit_foreign_key` | a foreign key to `starmap_object` spans several columns or is not validated | stop and ask; the schema is not the one of 1.30.4 |
| `9_rows` | the sizes of the tables `V562` rewrites | nothing |
| `10_old_transaction` | a transaction is open for longer than a minute; `V562` would wait for its locks | wait until it ends, or find its owner by the `pid` |

After every change run the check again.

Four properties of 1.30.4 shape the steps below. **The app deletes no storage place**: no page offers it.
**A new place on an object is refused** while a place, a city or a station is on it. **The UEX sync**, at
every backend start and every 24 hours, creates a place for each city and station it reports live that has
none, and gives a linked place the UEX name. **A link set by hand** is not protected there, and no import
and no sync changes it. So a finding is resolved by moving links, not by deleting places: a place whose
city or station keeps referencing it is never created a second time.

### Link a city or station

An admin opens `/admin/starmap`, finds the row under „UEX-Verknüpfungen“ and links it to its object. When
the game has no object for it, or another place is on that object, link it to a
[parking object](#park-one-of-two-places). Expected: the row shows the object, and the check no longer
names the place. To undo it, clear the link there.

### Lift a `reference_only` mark

Such a place belongs to a city or station that UEX does not report live, and no page of 1.30.4 shows it.
The next UEX sync lifts the mark by itself once UEX reports the row live. Otherwise it takes an
owner-approved write that a second person read, on `db-backend`, in one transaction, with the id the
check printed:

```sql
UPDATE location SET reference_only = false, hidden = true, version = version + 1
 WHERE id = '<place>' AND reference_only;
```

Expected: `UPDATE 1`. `hidden` keeps the place out of every picker, as the mark did. To undo it, set both
columns back. The place still needs an object: resolve its finding 1 as well.

### Park one of two places

One object can carry one place in 1.31.0, so one of the two gets another object for the time of the update.

1. **Decide which place stays.** At most one of the two was created on the object by an admin; that one
   has no link that could move and **stays**. When both come from UEX, the one of the **city** stays, and
   of two cities or two stations the one UEX reports live, then the one with the lower UEX id. That is the
   order in which 1.31.0 fills a place (REQ-P4K-036).
2. An admin picks a **parking object**: any object on `/admin/starmap` that shows no storage place and
   that no city or station links to, best one near the right place.
3. The admin links the city or station of the **other** place to the parking object. The place follows
   with its stock, ships and orders. The UEX sync leaves it alone, since its city or station still has a
   place. Until step 4 the exchange reports the parking object for this place.
4. **After the update**, on 1.31.0: move what lies at the parked place to the one that stayed, with the
   ordinary functions of the app, and hide the empty place on `/admin/locations`. Then link the city or
   station back to its object, choose „Nur den UEX-Ort verknüpfen“ and confirm that the place there takes
   it.

Expected after step 3: the check names neither place. To undo step 3, link the city or station back.

### A city or station links elsewhere

The line of finding 6 names the place's `object` and the one the city or station links to.

1. Note which of the two is right.
2. An admin links the city or station to `object`, also when that object has left the game; the list of
   `/admin/starmap` shows those too. Expected: findings 4 and 6 no longer name the place.
3. **After the update**, when the other object was right: link the city or station to it on 1.31.0. Choose
   „Lagerort mitnehmen“ when the place belongs there as well, and „Nur den UEX-Ort verknüpfen“ when the
   place is right where it is (REQ-P4K-117).

To undo step 2, link the city or station back.

## 2. The update window

**Condition: the backup changeover is finished.** The scripts of 1.30.4 fail on a second backup within
one UTC day, because the store refuses their clean-up, so without the new scripts step 3 cannot follow
the nightly backup.

1. **The early check** (owner): section 1, days ahead, so that a finding leaves time.
2. **Hold the writers** (owner). What the check saw stays true only while nothing writes storage places,
   starmap links or starmap objects:
   - **UEX sync.** It runs at every backend start and 24 hours after the end of the previous run, and
     no switch pauses it without a restart, which would start one. Read the last run and take a
     window that ends well before the next one:

     ```sh
     ${UPOD} logs --since 25h backend 2>&1 | grep 'Running scheduled task to update UEX data'
     ```

     Expected: one line per run. Do not restart the backend inside the window.
   - **P4K APPLY.** Tell the admins that nobody applies a P4K catalogue from here on. `/admin/p4k-import`
     shows no running import.
   - **Admin edits.** Tell the admins that nobody edits `/admin/starmap` or the storage places.
3. **The restore point** (owner): take a fresh backup as [`backup.md`](backup.md) describes, and note its
   time and snapshot id. Go on only when all of this is true:
   - The snapshot is younger than the start of the pause of step 2, so it holds the last state.
   - It holds the backend and the Keycloak database.
   - A restore of this snapshot has been checked: the databases came back complete in a place that is
     not the live one. A backup that only reported success is no proof.
   - Taking it did not restart the backend, because a start runs a UEX sync.
4. **The last check** (owner): section 1 again. It must be clean. Save the counts per place of section 3
   beside it. If the backend restarted or anything of step 2 ran since the backup, repeat steps 3 and 4.
5. **Promote** (owner), directly after the check: `gh workflow run promote.yml -f version=1.31.0`, with
   `-f host_scripts_installed=true` once the host scripts match the tag, and the approval on the
   `production` environment. Expected: the next tick of `basetool-deploy.timer`, at most 5 minutes later,
   logs `deploy successful` in `/var/log/basetool/deploy.log`. When the `host-scripts` job stops the run,
   nothing was promoted: follow
   [Before a promotion: the host scripts](deployment.md#before-a-promotion-the-host-scripts) and
   repeat steps 3 and 4 before the next dispatch.

## 3. After the deploy

The owner reads the host; all of it is read-only. An admin does the last two points in the app.

- **The migration step.** `journalctl CONTAINER_NAME=backend-migrate` ends with
  `The migration step applied … migration(s)`, and `${UCTL} status backend-migrate.service` shows
  `inactive (dead)` with `status=0/SUCCESS`.
- **Every place has its object.** On `db-backend`, in a `READ ONLY` transaction, this counts `0`; the
  number of places is the one `9_rows|location` showed before:

  ```sql
  SELECT count(*) FROM location l LEFT JOIN starmap_object o ON o.id = l.id WHERE o.id IS NULL;
  ```

- **Every place holds what it held.** Run this in step 4 of section 2 and again now, each time in a
  `READ ONLY` transaction and into a file outside the repository. It prints ids and counts, no names:

  ```sql
  SELECT l.id,
         (SELECT count(*) FROM inventory_item i WHERE i.location_id = l.id) AS stock_rows,
         (SELECT count(*) FROM ship s WHERE s.location_id = l.id) AS ships,
         (SELECT count(*) FROM refinery_order r WHERE r.location_id = l.id) AS refinery_orders
    FROM location l
   ORDER BY l.id;
  ```

  Expected: the same ids in both files. A count differs only where a member changed something in between;
  the migration moves no stock, ship or order.
- **The first UEX sync** ran after the start, and the log holds no
  `Storage-place reference reconciliation failed`.
- **The app.** A member's ships and stock name the places they named before, and the refinery-order
  form offers the same refineries. An admin opens `/admin/starmap`: the storage places, the proposals
  and the waiting stations load. P4K APPLY and admin edits are free again.
- **One moved id through the exchange**, once the catalogue scopes are granted
  ([#4265](https://github.com/krt-profit/basetool/issues/4265) section 5): take one row of
  `SELECT id, canonical_id FROM starmap_object_redirect LIMIT 1`. A client with
  `exchange.catalog.starmap.read` finds the pair as `fromBt` and `toBt` in the `redirects` of the starmap
  entry point (REQ-CATX-008).
- **What section 1 left for later**: the parked places and the links that go to another object.

## 4. Recovery

Establish first, read-only: the run's verdict in `/var/log/basetool/deploy.log`, the end of
`journalctl CONTAINER_NAME=backend-migrate`, and the newest row of `flyway_schema_history` with any
row that is not `success`.

**`:stable` names 1.31.0 from the promotion on, and `basetool-deploy.timer` ticks every 5 minutes.** A
failed target is tried again by itself, first after 10 minutes, then after doubling pauses of at most 6
hours. Whatever is restored meanwhile gets 1.31.0 again. So the first step of every way back is to stop
the timer.

**Why 1.30.4 does not come back by itself.** The automatic rollback starts the units of 1.30.4 on the
migrated database. Flyway ignores migrations it does not know, but `V525` drops two columns of `material`
that 1.30.4 maps, so its schema validation ends the start. The rollback works only while `V525` has not
run.

- **Failed before `V525`**: the automatic rollback restores 1.30.4, and it runs. Fix the cause, then
  `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`.
- **`V562` stopped.** The log names the state and the ids, and points here. `V562` runs in one
  transaction, so nothing of it is in the database, but the migrations before it are. The app is down
  until one of these is done; the owner chooses:
  - **[Restore](#restore-1304)** and resolve the finding in the app. Nothing is lost when no one wrote
    since the snapshot.
  - **Forward fix**: stop the timer and wait for a running deploy, as in step 1 of the
    [restore](#restore-1304). Resolve the named rows with SQL that a second person read, in one
    transaction, as an owner-approved write, then run `deploy.sh --force` and start the timers again. Here
    SQL replaces the app, which does not run.
- **Another migration stopped.** Its cause is not in this runbook, and no data is changed by hand to get
  past it. Read the error in the log of `backend-migrate`, then
  [restore](#restore-1304), and fix the migration in a new release. Go back to section 2 with that version.
- **Failed after the last migration**, typically a health check: fix the cause and apply 1.31.0 again with
  `--force`, or release a fix. [Restore](#restore-1304) remains, and loses every write since the snapshot.

### Restore 1.30.4

The owner does every step, as root on production from `/`, each after an explicit yes. The steps name
those of [`backup.md` → Restoring](backup.md#restoring-disaster-recovery) and use its variables.

**1.30.4 goes back before the data does.** When `deploy.sh` replaces 1.31.0 and misses its health gate, it
brings the release from before back, which is 1.31.0, and `backend-migrate` migrates whatever database is
there. So 1.30.4 starts on empty databases first, and the snapshot is loaded only once it runs. Until the
end of step 5 the app is down or empty, and nothing a member enters is kept: say so before step 2.

1. **Stop the timers and wait for a running deploy:**

   ```sh
   systemctl stop basetool-deploy.timer basetool-backup.timer
   flock /run/lock/basetool-deploy.lock true
   systemctl is-active basetool-deploy.timer
   ```

   Expected: the second command returns once no deploy runs, and the third prints `inactive`. To undo it,
   start both timers.
2. **Fetch the snapshot and empty the databases.** Steps 1 to 5 of `backup.md` with the snapshot of
   section 2, step 3, and the two role scripts from the tag `v1.30.4`. Then the start of step 6 there, for
   **both** databases, because 1.31.0 also brings a newer Keycloak: stop the services, save the erasure
   register, `dropdb`, `createdb` and the init scripts. **Stop before the first `pg_restore`.** Check that
   `erased-accounts.current.txt` was written: it is the only copy of the deletions since the snapshot.
3. **Put 1.30.4 back.** The release the host records decides how, not the last verdict in `deploy.log`:

   ```sh
   cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --tag 1.30.4 --check-only
   ```

   - It logs `check-only: would deploy`: the host records 1.31.0. Run
     `sudo -u deploy /opt/basetool/scripts/deploy.sh --tag 1.30.4 --force`. `--tag` holds for this run
     only, and `--force` passes the comparison of the host scripts.
   - It logs `no change`, `would re-apply` or `would restart`: the host records 1.30.4. Run
     `sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply --force`, which puts back the units, the
     configuration and the provider JAR of 1.30.4.

   Expected: `deploy successful`, and the first command logs `no change` now. **Go on only then.** A missed
   health gate costs no data, because both databases are empty:
   - `rolled back to previous digest pin successfully`: 1.31.0 runs again and has migrated the empty
     database. Fix the cause, empty both databases as in step 2 **without saving the erasure register
     again**, and repeat this step.
   - `on a re-apply of the deployed release — not rolling back`: 1.30.4 stays in place. Fix the cause and
     repeat this step.
4. **Load the snapshot** with the whole of step 6 there, for both databases, but **without the command that
   writes `erased-accounts.current.txt`**: it would overwrite the saved register with an empty one.
   Expected: the newest version in `flyway_schema_history` is `520`, and every row is `success`. A higher
   version means that 1.31.0 migrated this database: go back to step 2 without saving the register.
5. **Load the deletions and start the app** with step 7 there, exactly in its order and with `systemctl`,
   never with `deploy.sh`, which would start the frontend at once: load the ids, start Keycloak and the
   backend **only**, wait until `basetool_erasure_register_pending_count` is `0`, and only then start the
   ingest gateway and the frontend. Expected: 1.30.4 serves with the data of the snapshot.
6. **Clean up** with step 8 there, but start **only** `basetool-backup.timer`. `basetool-deploy.timer`
   stays stopped, because `:stable` still names 1.31.0.
7. **Start the deploy timer again**, `systemctl start basetool-deploy.timer`, only in one of these states:
   - **1.31.0 comes next.** The finding is resolved in the app, and steps 2 to 4 of section 2 are done
     again: the start of 1.30.4 ran a UEX sync, and the old backup does not hold the resolution. No new
     promotion is needed. `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force` applies 1.31.0
     at once; start the timer after it.
   - **1.30.4 stays for now.** Promote it back with
     `gh workflow run promote.yml -f version=1.30.4 -f host_scripts_installed=true` and the approval. The
     host **keeps the scripts of 1.31.0**, because the backup script of 1.30.4 no longer fits the store;
     the difference is a warning while the deployed release is the target. Before the timer starts,
     `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --check-only` must report
     `no change (already at target digests, running stack verified)`. The testing images do not go back
     with it.

## 5. A development or sandbox database

A database that was filled by a UEX sync and never saw a P4K catalogue has storage places without
objects, so `V562` stops there as well. Such a database holds nothing worth moving: recreate it with
`down --volumes`. To keep it, import a P4K catalogue with 1.30.4 first and resolve what the check
of section 1 still reports. A fresh database, the E2E seed and the sandbox seed are not affected: they
create their own starmap objects.
