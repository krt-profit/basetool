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

## Verification monitoring

Before publication, follow the [first installation procedure](ci-verification.md#first-installation-in-1310)
for the December `origins` finding. Preserve the technical recovery record across subsequent
release checks. Repeat the fresh protected verification on each required revision. Do not
reopen that historical finding merely because the host is now collecting new observations.
Investigate any new failure separately.

After the observability role below is installed, verify the production timer, public results
and dashboard. With separate authorization, exercise the operations email route and record
receipt times for the warning and its resolution in the restricted operations record.
Keep [#4583](https://github.com/krt-profit/basetool/issues/4583) and the delivery step in
[#4265](https://github.com/krt-profit/basetool/issues/4265) open until both receipts are confirmed.

## Hosts in scope

Before each dispatch, the operations team records when and how it verified the state of testing.
If the state is uncertain, stop until verified. An unreachable host alone proves nothing.

- **Active testing.** Prepare both hosts and run the release checks below on each at the indicated
  stage. If `:testing` is ahead, stop and check its target. Do not downgrade its scripts.
- **Inactive testing.** Complete all release checks on production. To exclude testing, document
  that it is powered off or that the stack is stopped, `basetool-deploy.timer` is disabled and
  inactive and no deploy is running. In either case record how startup, external automation and
  manual deployment are blocked, including after a reboot.

`sync-testing` can still advance the `:testing` tags. Before allowing applications on the excluded
host to start or deploy, complete the applicable host steps below. Verify scripts and companions against
the actual target, provision `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY`, verify the restore of a
fresh backup and repeat the storage-place check in section 1 until clean.

For the upgrade from 1.30.4 the [host comparison](deployment.md#before-a-promotion-the-host-scripts)
includes `ci_metrics.py`. In addition to `--tags deploy,scripts`, check and apply
`--tags observability` on each included host with the same controller and host limit.
Repeat the comparison and verify `basetool-ci-metrics.timer`. On an excluded host this
step belongs to its later preparation.

**While deployment must stay blocked**, keep independent startup and deployment controls in place
throughout the role run. The [role](../ansible/roles/basetool_host/tasks/25-scripts.yml) enables
`basetool-deploy.timer` for the next boot. [Containers can start independently](backup.md#restoring-disaster-recovery).
After the role runs, disable the timer again. Verify that it is disabled and inactive and that no
deploy is running. Keep the controls until all checks pass.

## What 1.31.0 needs beyond the promotion

In this order:

| Step | Brought by | Where it is described |
|---|---|---|
| `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` is set in `basetool.env`; the ingest does not start without it | REQ-CATX-014 | [`deployment.md` → pseudonym key](deployment.md#the-public-catalogue-switch-and-its-pseudonym-key) |
| `APP_DB_QUERY_TIMEOUT_MS` is not set in `basetool.env`, or is 25500 or more; the backend does not start with a lower one unless `APP_DB_LOCK_TIMEOUT_MS` is set below it, counted in whole seconds. 1.30.4 ignores the variable there, 1.31.0 reads it | REQ-DATA-009 | [`README.md`](../README.md), environment variables |
| The storage-place check finds nothing, days ahead | REQ-P4K-115 | section 1 |
| The backup changeover is **finished**, with one green backup and one green restore drill of the new scripts | #4518 | [#4265](https://github.com/krt-profit/basetool/issues/4265) section 2, [`backup.md`](backup.md) |
| The host scripts and their companions match the 1.31.0 tag; the way back needs their `deploy.sh --install-only` | ADR-0247, REQ-OPS-075 | [`deployment.md` → host scripts](deployment.md#before-a-promotion-the-host-scripts) |
| The access list of `redis-shared` is rendered again and loaded, after the host scripts and before the update; without it every trade-route job answers `503`. It can be done days ahead, because 1.30.4 does not use the new keys | REQ-TRADE-039 | [`deployment.md` → the Redis ACL](deployment.md#the-redis-acl) |
| Nothing writes storage places, starmap links or starmap objects from before the backup until 1.31.0 serves | REQ-P4K-115 | section 2, step 2 |
| A fresh backup directly before the update, its restore checked | this runbook | section 2, step 3 |
| The storage-place check finds nothing, again | REQ-P4K-115 | section 2, step 4 |
| **After** the update: Prometheus has loaded the changed alert rules, with the six new ones for trade routes among them: `TradeRoutePriceSyncStale`, `TradeRoutePriceRangeSyncStale`, `TradeRouteSnapshotStale`, `TradeRouteJobFailures`, `TradeRouteSearchLaneSaturated` and `TradeRouteDeadlineHits`. The deploy brings them | REQ-OBS-006 | [`alerts.md`](../monitoring/alerts.md) |
| **After** the update, run `scripts/provision-keycloak-realm.py` with the new login theme in place. Review the dry run before approving `--apply`. Check the ten catalogue, six trade-route and stop-rating, and four loadout scopes in [`EXCHANGE_SCOPES`](../scripts/provision-keycloak-realm.py) before granting any of them | REQ-OPS-033, REQ-LXCH-012 | [`deployment.md` → Keycloak realm shape](deployment.md#keycloak-realm-shape) |

The four loadout scopes are `exchange.loadouts.read`, `exchange.loadouts.write`,
`exchange.loadouts.notes` and `exchange.loadouts.share`. Check the two languages of the consent
page, including the use of loadouts in routes and flights under the read permission.
A scope in the realm does not grant it to a client. Keep client approvals and user consent
separate. Loadout writes, notes and sharing each require `exchange.loadouts.read`, which in
turn requires `exchange.hangar.read`. Check catalogue prerequisites under REQ-CATX-014.
Trade-route writes and stop-rating writes each require the matching read scope.

**Pending confirmations on every upgraded stack.** A change set opened on 1.30.4 expires at
cutover. The member should check the outcome and sync current data before requesting only the
changes still needed. Review a new link if the new request needs confirmation. Never resend
automatically. If a shared stock request may have been sent or held for confirmation on 1.30.4,
check the bookings and current stock first, even if the member confirmed it after the update.
Those requests have no durable seven-day key. Repeating one can book twice. Stop if the
outcome is unclear. Only request changes known to be missing, with a new key for a changed
request. For requests known to have started on 1.31.0, follow
[When the answer was lost](exchange/sync-guide.md#when-the-answer-was-lost).

Once the last 1.30.4 frontend has stopped writing, remove the obsolete field
`sessionAttr:connectedApps.massChanges` from Spring Session hashes in `redis-session`.
This requires a separately approved maintenance action on production. Scan
`basetool:session:sessions:*` with `SCAN` until cursor zero, in bounded batches, filtering
for hashes so the expiry keys are skipped. Apply `HDEL` to that field alone. Include idle
sessions. Do not read their contents or record keys. Repeat the scan with `HEXISTS` and
verify the total is zero. Keep all other fields and the remaining session lifetimes.
The field cannot be recovered from the new frontend. Running the cleanup again is safe.

The shared store may still hold unopened batches staged on 1.30.4. Allow the previous
`BASETOOL_INGEST_HANDOFF_TTL` (`APP_INGEST_HANDOFF_TTL` in the container, 30 minutes by default) to elapse after the last old gateway
writer. If it was longer, account for that interval before declaring the cutover complete.
Do not flush the shared store. New batches expire no later than 30 minutes from staging.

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

**Before the window**, the owner completes the [publication checks](release-evidence.md#publication-checks)
even if testing is inactive. Verify both workflow results, all nine assets including
`release-evidence.zip`, the archive digest and attestation, and the immutable flag.
[Record the outcome](release-evidence.md#rollout-and-monitoring) and investigate any missing
or failed check before promotion (REQ-OPS-088).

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
   time, its snapshot id and the newest migration ([section 4](#4-recovery) has the command; `520` on a
   1.30.4 that never tried 1.31.0). Go on only when all of this is true:
   - The snapshot is younger than the start of the pause of step 2, so it holds the last state.
   - It holds the backend and the Keycloak database.
   - A restore of this snapshot has been checked: the databases came back complete in a place that is
     not the live one. A backup that only reported success is no proof.
   - Taking it did not restart the backend, because a start runs a UEX sync.
4. **The last check** (owner): section 1 again. It must be clean. Save the counts per place of section 3
   beside it. If the backend restarted or anything of step 2 ran since the backup, repeat steps 3 and 4.
   Before promotion, count the rows of `exchange_journal` in a read-only session (`SELECT count(*) FROM exchange_journal`).
   Compare the result with the V795 measurements in [#4265](https://github.com/krt-profit/basetool/issues/4265).
   V795 numbers every journal entry under an exclusive lock. The 600 seconds available to
   the migration step cover all pending migrations together.
5. **Promote** (owner) directly after the check. On every [host in scope](#hosts-in-scope), confirm
   the role ran from the tag and [scripts and companions match](deployment.md#before-a-promotion-the-host-scripts).
   Choose one dispatch according to the verified state of testing.

   - **Active testing.** Confirm both hosts. Expect `production and testing` in the `host-scripts` summary.

     ```sh
     gh workflow run promote.yml --ref main -f version=1.31.0 -f host_scripts_installed=true
     ```

   - **Inactive testing.** Confirm production and the documented exclusion. Expect `production only`
     and `testing_inactive_1_31_0=true` in the `host-scripts` summary.

     ```sh
     gh workflow run promote.yml --ref main -f version=1.31.0 -f host_scripts_installed=true -f testing_inactive_1_31_0=true
     ```

   Before approving on the `production` environment, recheck the evidence and the expected summary.
   Stop if the scope has changed or the summary differs. Check all six digests
   and their [verification results](deployment.md#promoting-to-production). Record the outcome of
   `sync-testing` after promotion. The next tick of `basetool-deploy.timer`, at most 5 minutes later,
   should log `deploy successful` in `/var/log/basetool/deploy.log`. When the `host-scripts` job stops
   the run, nothing was promoted. Resolve the mismatch and repeat steps 3 and 4 before retrying.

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
- **The next patch.** When a patch changes many GUIDs, its preview shows the mass guard for the starmap
  objects. Tick „Trotzdem markieren und entfernen" for that first P4K APPLY, once the preview's report
  names the storage places that move (`p4k_uuid`). Without the box no place follows its station, no
  later APPLY moves one either, and an admin decides about each place (REQ-P4K-116). Then look at the open
  cases of the starmap objects on `/admin/p4k-import`: a place whose location left the game has one there,
  as „UEX-Ort mit Lagerort: passt nicht mehr eindeutig zu seinem Sternenkarten-Objekt" or „Lagerort,
  dessen Ort nicht mehr im Spiel ist". A loss an admin kept under the reason of 1.30.4, „Lagerort ohne
  Spielerlager im Spiel", opens there once more after the first import.

## 4. Recovery

**First stop the timers.** `:stable` names 1.31.0 from the promotion on, and the deploy timer tries a
failed target again by itself, so it would put 1.31.0 on whatever is restored meanwhile. `disable`, because
a reboot starts an enabled timer:

```sh
systemctl disable --now basetool-deploy.timer basetool-backup.timer
while systemctl is-active basetool-deploy.service basetool-backup.service | grep -qx activating; do sleep 5; done
flock /run/lock/basetool-deploy.lock true
```

Expected: the last line returns once no deploy and no backup runs. To undo it:
`systemctl enable --now basetool-deploy.timer basetool-backup.timer`.

**Then establish how far it came**, read-only: the verdict in `/var/log/basetool/deploy.log`, the end of
`journalctl CONTAINER_NAME=backend-migrate`, and the newest migrations:

```sh
${UPOD} exec db-backend sh -c 'PGOPTIONS="-c default_transaction_read_only=on" psql -X -At -U "$POSTGRES_USER" -d "$POSTGRES_DB" -p 15432 -c "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5"'
```

| State | What to do |
|---|---|
| Failed before `V525` | the automatic rollback has put 1.30.4 back, and it runs: [try again](#try-1310-again) |
| `V562` stopped | the log names the state and the ids. The app is down. The owner chooses: [forward fix](#forward-fix-after-v562) or [restore](#restore-1304) |
| Another migration stopped, from `V525` on | change no data by hand. [Restore](#restore-1304), and fix the migration in a new release |
| Failed after the last migration, typically a health check | fix the cause and run `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`, or release a fix. The restore is the last resort |

From `V525` on the automatic rollback cannot help: `V525` drops two columns of `material` that 1.30.4 maps,
so 1.30.4 does not start on that database.

**A restore loses everything members wrote since the snapshot. The forward fix loses nothing.**

### Try 1.31.0 again

Members have worked on 1.30.4 since, and its start ran a UEX sync, so the check and the backup of before
no longer hold.

1. Leave the timers disabled and fix the cause.
2. Repeat steps 2 to 4 of section 2.
3. `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`. Expected: `deploy successful`.
4. Enable the timers again.

### Forward fix after `V562`

`V562` runs in one transaction, so nothing of it is in the database; the migrations before it are. SQL
replaces the app here, which does not run.

1. Resolve the named rows with SQL that a second person read, in one transaction, as an owner-approved
   write.
2. `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --force`. Expected: `deploy successful`. When
   `V562` stops again, its log names what is left.
3. Enable the timers again.

### Restore 1.30.4

The owner does every step as root on production, each after an explicit yes. It is
[`backup.md` → Restoring](backup.md#restoring-disaster-recovery), step by step, with these values. Tell the
members before the databases are replaced that everything since the snapshot is lost.

1. **Steps 1 to 4** with the snapshot of section 2, step 3, and the two role scripts from the tag
   `v1.30.4`.
2. **Step 5** with `--tag 1.30.4 --install-only --force`. `--force`, because the host has the scripts of
   1.31.0 and 1.31.0 also brings a newer Keycloak.
3. **Step 6 for both databases.** Its first `dropdb` is the last moment to
   [go to 1.31.0 instead](#from-the-restore-back-to-1310). Then run the command for the newest migrations
   from above. Expected: the version noted with the snapshot, and `t` in every row. A higher version
   means that this is not the snapshot: repeat step 6 without saving the register again.
4. **Step 7** up to its end, with `--reapply --force`.
5. **Step 8**, but enable **only** the backup timer: `systemctl enable --now basetool-backup.timer`.
6. **Resume automatic deployment** with `systemctl enable --now basetool-deploy.timer` only when
   the conditions for the chosen release are met.
   - **1.31.0 comes next.** The finding is resolved in the app, and [Try 1.31.0 again](#try-1310-again) is
     done. It needs no new promotion.
   - **1.30.4 stays for now.** Keep the deploy timer disabled and backups running as in step 5.
     The host keeps the scripts of 1.31.0 because the backup script of 1.30.4 no longer fits the
     store. In this state the owner cannot confirm `host_scripts_installed=true` for 1.30.4.
     The testing exception applies only to 1.31.0. Stay in this state until 1.31.0 is installed
     and verified as above, or all [normal promotion criteria](deployment.md#promoting-to-production)
     can be met for 1.30.4. Before promoting 1.30.4 again, require the matching role run and host
     checks on both hosts, plus verified digests, signatures and build provenance for all six
     artifacts, including the release attestations for reused images. Missing evidence blocks
     promotion. [Keep deployment blocked](#hosts-in-scope) through the role run and verification.
     After approval and promotion run `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --check-only`.
     Enable the deploy timer only if the command reports
     `no change (already at target digests, running stack verified)` **and exits with status 0**.
     The testing images do not go back with it.

### From the restore back to 1.31.0

This leaves a restore that has been started, for the [forward fix](#forward-fix-after-v562) or for
[another try](#try-1310-again). Step 5 of `backup.md` holds every other run back, so their
`deploy.sh --force` is refused from there on. The owner does every step as root on production, each after
an explicit yes.

**It is possible only until the first `dropdb` of step 6.** Up to there both databases are the ones 1.31.0
migrated, and nothing members wrote is lost. From the first `dropdb` on, finish the restore up to its last
step; [Try 1.31.0 again](#try-1310-again) then works as written.

1. Leave the timers disabled. After a stop of `V562`, resolve the named rows as in step 1 of the forward
   fix; `db-backend` runs.
2. When step 2 of `backup.md` is done, the host configuration is the one of the snapshot. Make again what
   was changed in it since.
3. Before step 5 of `backup.md` has run, go on with `deploy.sh --force` as written in the section you came
   for. Afterwards install 1.31.0, with the applications still stopped:
   `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --tag 1.31.0 --install-only --force`. Expected:
   `the release is installed and recorded, nothing was started`.
4. `cd / && sudo -u deploy /opt/basetool/scripts/deploy.sh --reapply --force`. Expected:
   `deploy successful`. A failure rolls nothing back: fix the cause and repeat this command.
5. Delete the unpacked snapshot, `rm -rf /var/lib/basetool/backup/restore`, because it holds secrets in
   plain text. Then enable the timers again.

### How a run of `deploy.sh` ends

The last lines of its output and of `/var/log/basetool/deploy.log`:

| Line | What to do |
|---|---|
| `deploy successful` | go on |
| `the release is installed and recorded, nothing was started` | `--install-only` is done: go on |
| `[…] not stopped` | stop the named services, repeat |
| `another deploy is in progress` | wait for it with the `flock` line above, repeat |
| `HOST SCRIPTS: […]` or `differs (on this host: …)` | nothing was changed. On the way to 1.30.4 repeat with `--force`; on the way to 1.31.0 install its host scripts |
| `cannot resolve …`, `login to … failed`, `SECURITY: …`, `PRE-FLIGHT: …` | nothing was started. Fix what the line names, repeat |
| any other failure of `--install-only` | nothing was started, but the files may be partly replaced: a failed install of the recorded release puts nothing back, and after a failed 1.31.0 the record still names 1.30.4. Fix the cause and repeat the same command, with the same options |
| `--install-only has run on this host and no release has been applied since` | a restore was started and not finished, so `deploy.sh --force` starts nothing. To finish it, go on with its next step. To go to 1.31.0 instead: [from the restore back to 1.31.0](#from-the-restore-back-to-1310) |
| `on a re-apply of the deployed release — not rolling back` | the release stays in place and the data is untouched. Fix the unit it names, repeat `--reapply --force` |
| `--reapply: … refusing to guess` | the pins and the record name different releases. Repeat the `--install-only` command of the restore, then `--reapply --force` |
| `rolled back to previous digest pin successfully` | 1.31.0 failed and 1.30.4 runs: it stopped before `V525` |
| `rollback ALSO failed` | 1.31.0 failed, and 1.30.4 does not start on the migrated database: use the table at the top |

## 5. A development or sandbox database

A database that was filled by a UEX sync and never saw a P4K catalogue has storage places without
objects, so `V562` stops there as well. Such a database holds nothing worth moving: recreate it with
`down --volumes`. To keep it, import a P4K catalogue with 1.30.4 first and resolve what the check
of section 1 still reports. A fresh database, the E2E seed and the sandbox seed are not affected: they
create their own starmap objects.
