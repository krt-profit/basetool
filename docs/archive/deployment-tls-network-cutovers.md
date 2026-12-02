# Deployment cutovers for internal TLS and networks

> **Archived.** These are the recorded production cutovers of September and October 2026 and the former shared-keystore procedure. The network example lists the later Redis split topology. The observations describe the dates given, including the then-pending testing-host work.
> For current maintenance, use [network changes](../deployment.md#network-changes-are-installed-not-applied), [Grafana upstream TLS](../deployment.md#the-edge-verifies-grafana) or [internal TLS rotation](../deployment.md#internal-keystore-and-certificate-rotation).

### Network changes are installed, not applied

A changed `.network` unit reaches the host like any other and is **not** applied by it: Quadlet
creates a network with `podman network create --ignore`, so an existing network keeps its old
settings until it is removed and recreated. `deploy.sh` does not do that on its own (it would be a
full-stack outage behind an automatic tick). Take it as a maintenance, testing host first, with the
members of the changed networks stopped. For the 2026-09-22 change that made the data networks
`Internal=true` (ADR-0162):

> [!note] Applied on production 2026-09-25 (#1992), testing host not yet
> The owner chose production directly. The block below ran as written: members stopped 16:21:46 UTC,
> all five networks recreated `internal=true`, everything up again 16:24:00 — a full outage of about
> **2.5 minutes** (the edge served 166 maintenance-page 5xx). Checked afterwards: all ten members
> healthy; `db-backend`, `db-keycloak` and `redis` have no default route (`/proc/net/route`), while
> `backend` and `keycloak` keep theirs through their other networks (Keycloak still reaches Discord);
> `backend` resolves `db-backend`; both exporters report `pg_up 1` / `redis_up 1`. The testing host
> still runs the old networks.

```bash
systemctl stop basetool-deploy.timer
# every member of the six networks; stopping a database also stops what Requires= it
${UCTL} stop frontend.service ingest.service backend.service keycloak.service \
  postgres-exporter-backend.service postgres-exporter-keycloak.service redis-session-exporter.service redis-shared-exporter.service \
  db-backend.service db-keycloak.service redis-session.service redis-shared.service
${UPOD} network rm net-db-backend net-db-keycloak net-redis-backend net-redis-frontend net-redis-ingest net-redis-session
${UCTL} restart net-db-backend-network.service net-db-keycloak-network.service \
  net-redis-backend-network.service net-redis-frontend-network.service net-redis-ingest-network.service \
  net-redis-session-network.service
for n in net-db-backend net-db-keycloak net-redis-backend net-redis-frontend net-redis-ingest net-redis-session; do
  ${UPOD} network inspect "$n" --format "$n {{.Internal}}"          # expect: true
done
${UCTL} start db-backend.service db-keycloak.service redis-session.service redis-shared.service
${UCTL} start keycloak.service backend.service ingest.service frontend.service \
  postgres-exporter-backend.service postgres-exporter-keycloak.service redis-session-exporter.service \
  redis-shared-exporter.service
systemctl start basetool-deploy.timer
```

Then `python scripts/check-conformance.py --ssh <host>` from a workstation, and from inside a
database container confirm there is no way out: `${UPOD} exec db-backend wget -q -T 5 -O- https://1.1.1.1`
must fail, while `${UPOD} exec backend …` still resolves `db-backend`.

### The edge verifies Grafana

Every upstream the edge re-encrypts to is verified against the internal CA
(`include/upstream-tls.conf`), except Grafana: it serves its own self-signed certificate
(`/etc/basetool/monitoring/certs/grafana.crt`, minted once per host, [`monitoring/README.md`](../../monitoring/README.md)
step 3). Since 2026-09-23 the edge can verify that hop too, pinning that very certificate as the
Grafana upstream's only anchor and checking the name `grafana` (`include/upstream-grafana-tls.conf`,
REQ-OBS-008). It is behind **`EDGE_GRAFANA_UPSTREAM_VERIFY`**, `off` by default, so the release that
carries it changes nothing but one read-only mount: the edge now mounts `grafana.crt`, the same file
Grafana itself needs to start. `deploy.sh`'s mount pre-flight reads the units **already installed**
at the start of a tick (before the tick installs the incoming bundle's), so it does not stop the
release that *adds* this mount: with the file missing, that release fails at the edge's start and
the health gate rolls it back; only later ticks refuse it up front. The
file exists wherever Grafana runs, and on production it was confirmed on 2026-09-25.

> [!note] Applied on production 2026-09-25 (~15:40 UTC, #2039)
> Exactly as below. The edge logged `Grafana's upstream certificate is verified (pinned)` and
> Grafana's `/api/health` answered `200`. The re-mint rule at the end of this section now applies
> to production.

**Precondition** (read-only): the certificate names `grafana`.

```bash
openssl x509 -in /etc/basetool/monitoring/certs/grafana.crt -noout -subject -enddate -ext subjectAltName
# subjectAltName must list DNS:grafana; enddate in the future
```

If it does not, re-mint it first (monitoring/README.md step 3) and restart Grafana.

**Apply** (as root, from `/`; a production write, so it waits for the owner's yes):

```bash
cd /
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
printf 'EDGE_GRAFANA_UPSTREAM_VERIFY=on\n' >> /etc/basetool/basetool.env
grep -c '^EDGE_GRAFANA_UPSTREAM_VERIFY=' /etc/basetool/basetool.env              # 1
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
${UCTL} restart edge.service                                            # blocks until healthy
${UPOD} logs --since 2m edge 2>&1 | grep "Grafana's upstream"           # ... is verified (pinned)
curl -sS -o /dev/null -w '%{http_code}\n' "https://$(sed -n 's/^EDGE_HOST_GRAFANA=//p' /etc/basetool/basetool.env)/api/health"   # 200
```

A verification failure shows as the maintenance page / `503` on the Grafana host and an
`upstream SSL certificate verify error` line in the edge log. **Rollback:** delete the line, render
`env.d/` again, restart the edge.

**From then on, a re-minted `grafana.crt` needs the edge restarted as well as Grafana:** the edge
mounts the file (a single-file mount pins the inode) and pins its contents. Until the restart the
edge refuses the new certificate and Grafana answers `503`.

## Internal TLS: per-service certificates from a private CA

REQ-SEC-070, ADR-0211, audit finding ING-SEC-04. **Every production step below is a write and
needs @greluc's explicit yes, in chat, per step.** Nothing here happens by itself: the release that
ships this is inert, and the switches are host files the owner creates and host variables the owner
sets.

> [!note] Where production stands (2026-09-25)
> - **Step 0** — done with the 1.11.0 role run (~11:5x UTC).
> - **Step 1** — done ~15:40 UTC. The pre-check gave `Verification: OK` for all four services;
>   `INTERNAL_TLS_VERIFY_HOSTNAME=true`, frontend and ingest restarted healthy.
> - **Step 2** — 2a–2e done ~15:52 UTC exactly as written: the mint printed `The CA key no longer
>   exists.`; `/etc/basetool/secrets/tls` holds `backend.p12 ca.crt frontend.p12 ingest.p12 keycloak.p12
>   legacy-shared.crt truststore.p12`; `basetool-ca.crt` carries two anchors; edge, Prometheus and
>   blackbox restarted with no edge verify error. **2f** turned up a pre-existing defect — the SPI
>   truststore `basetool.env` named had never existed — and was done by building one by hand;
>   keycloak's mount of the internal truststore has since replaced it (see 2f below).
> - **Step 3** — done with **v1.12.0** (promote run 36168223771 at 17:39 UTC, deploy 17:38–17:44
>   UTC): backend, frontend, ingest and Keycloak mount `/etc/basetool/secrets/tls/<service>.p12`, the
>   three apps mount `/etc/basetool/secrets/tls/truststore.p12` as the internal truststore, and all four
>   answer `Verification: OK` against `/etc/basetool/secrets/tls/ca.crt` with `-verify_hostname`.
> - **Step 4** — done 17:58–18:03 UTC, the owner's choice the same evening rather than a day
>   later. `basetool-ca.crt` is the CA alone (one anchor), the then hand-built SPI truststore held
>   only `internal-ca`, `truststore.p12` only `ca`, and `basetool-cert-expiry` reports the CA's
>   expiry (2036).
>   The step-4 command as documented **failed** on the root-owned truststore and was redone with a
>   working copy at 18:01 — the step below is now written in that form (see *As run on
>   production*). **Rollout complete on production.** A release rollback to 1.11.0 or older now
>   needs the old certificate re-trusted first ([Step 4](#step-4--drop-the-old-certificate)).

**Why.** The shared `/etc/basetool/secrets/keystore.p12` is the identity of backend, frontend, ingest and
Keycloak at once, and — self-signed — also the anchor every one of them trusts. A key read out of
the internet-facing ingest container is therefore the backend's and Keycloak's key too. After the
rollout each service holds a leaf of its own, signed by a CA whose key no longer exists, and clients
trust only that CA and check the name.

**What the release changed on its own: nothing.** Every new mount fell back to the shared keystore
and every new switch defaulted to the old behaviour. The rollout has run; the table keeps both
states so a rollback can be read off it:

| Knob | Where | Before the rollout | After the rollout (current) |
|---|---|---|---|
| `INTERNAL_TLS_VERIFY_HOSTNAME` | host `basetool.env` → `env.d` (frontend, ingest) | `false` | `true` (the compose and `env.d` default since #2036, and the default of both jars) |
| `BASETOOL_BACKEND_KEYSTORE_HOST_PATH` / `_FRONTEND_` / `_INGEST_` / `_KEYCLOAK_` | baked into the units by `generate-quadlet.py` (`PATH_VARS`) | `/etc/basetool/secrets/keystore.p12` | `/etc/basetool/secrets/tls/<service>.p12` |
| `BASETOOL_INTERNAL_TRUSTSTORE_HOST_PATH` → `/run/secrets/internal-truststore.p12` | baked, as above | `/etc/basetool/secrets/keystore.p12` | `/etc/basetool/secrets/tls/truststore.p12` |
| `BASETOOL_TRUSTSTORE_HOST_PATH` → `/run/secrets/truststore.p12` (REQ-OPS-022's JVM-truststore default; production's JVM truststore is the role's separate `jvm-truststore.p12` drop-in) | baked, as above | `/etc/basetool/secrets/keystore.p12` — the shared **private key**, mounted into all three apps | `/etc/basetool/secrets/tls/truststore.p12`, so no container holds the old key |
| `/etc/basetool/monitoring/certs/basetool-ca.crt` (edge, Prometheus, blackbox) | host file | the shared certificate | the internal CA |
| `KRT_BACKEND_TRUSTSTORE_PATH` / `_PASSWORD` (Keycloak SPI precheck) | `docker-compose.yml` → the generated keycloak unit and `env.d/keycloak.env` (before: host `basetool.env` + a hand-installed keycloak drop-in) | a hand-built `/etc/basetool/secrets/backend-truststore.p12` with the shared certificate (alias `backend`) | `/run/secrets/internal-truststore.p12`, the same `tls/truststore.p12` the apps mount, with their password (ADR-0051 amendment) |

The four `*_KEYSTORE_HOST_PATH` and the two truststore paths are **baked**: setting them in `basetool.env` does
nothing on the Podman host (`check-conformance.py` → `env-reaches-the-units` says so). They moved
with #2036 (v1.12.0), which flipped `PATH_VARS`; a release carrying it must not be promoted onto a
host that has not run step 2.

**The transition trick.** Until step 4 the CA-only truststore and `basetool-ca.crt` carry **the old
shared certificate as a second anchor**. Every client then accepts either certificate, so the order
in which services restart in step 3 cannot break a handshake, and a rollback to the old release is
a restart, not a re-mint.

Common prelude for every step (as root on the host):

```bash
cd /
BASETOOL_UID=$(id -u basetool); B=$(grep '^basetool:' /etc/subuid | cut -d: -f2)
UCTL="sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} systemctl --user"; UPOD="sudo -u basetool podman"
```

### Step 0 — tooling on the host

The mint script, the per-mount deploy pre-flight and the backup capture of `/etc/basetool/secrets/tls`
reach the host through the role, not through the release (ADR-0188). From the workstation (WSL):

```bash
ansible-playbook site.yml --limit production --tags scripts --check --diff
ansible-playbook site.yml --limit production --tags scripts
```

Expected: `mint-internal-tls.sh`, `deploy.sh`, `backup.sh` changed under `/opt/basetool/scripts/`,
plus `render-redis-acl.py` and the two `redis-*-users.acl.tmpl` templates if the Redis ACL renderer
([The Redis ACL](../deployment.md#the-redis-acl)) was not installed before — the same run installs all three.
Rollback: re-run the role from the previous commit.

### Step 1 — check the names (independent of everything else)

The shared certificate already names every service, so hostname verification can go on first. Prove
it before switching, from inside the stack's network namespace (read-only; `openssl` is the host's):

```bash
IP=$(${UPOD} inspect backend --format '{{range .NetworkSettings.Networks}}{{.IPAddress}} {{end}}' | awk '{print $1}')
sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} podman unshare --rootless-netns \
  openssl s_client -connect "${IP}:11261" -servername backend -verify_hostname backend \
  -CAfile /etc/basetool/monitoring/certs/basetool-ca.crt -verify_return_error </dev/null 2>&1 \
  | grep -E 'Verify return code|Verification'
```

Expected: `Verification: OK` and `Verify return code: 0 (ok)`. A `hostname mismatch` stops here. (The
blackbox `https_internal` probes give the same verdict continuously — `probe_success` of the
internal targets.)

Then switch it on — the variable reaches the containers through `env.d`:

```bash
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
printf 'INTERNAL_TLS_VERIFY_HOSTNAME=true\n' >> /etc/basetool/basetool.env
grep -c '^INTERNAL_TLS_VERIFY_HOSTNAME=' /etc/basetool/basetool.env      # 1
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
grep -H INTERNAL_TLS_VERIFY_HOSTNAME /etc/basetool/env.d/frontend.env /etc/basetool/env.d/ingest.env
${UCTL} restart ingest.service frontend.service     # each blocks until healthy
```

Expected: both `=true`, both units healthy (the frontend's readiness follows the same flag, so a
wrong name fails the restart instead of failing silently later). **Rollback:** delete the line,
re-render, restart the same two units.

### Step 2 — mint the material and widen every trust anchor

Nothing serves the new certificates yet; this step only makes every client **also** trust them.

```bash
# 2a. The directory: basetool-owned (container root), traversable for the deploy pre-flight.
install -d -o basetool -g basetool -m 0755 /etc/basetool/secrets/tls

# 2b. Mint, through the backend image (the host has no JDK). The password is the keystore password
#     every consumer already reads (SERVER_SSL_KEY_STORE_PASSWORD / KC_HTTPS_KEY_STORE_PASSWORD),
#     passed through the environment, never argv.
IMG=$(${UPOD} container inspect backend --format '{{.ImageName}}')
export TLS_STORE_PASSWORD="$(sed -n 's/^SERVER_SSL_KEY_STORE_PASSWORD=//p' /etc/basetool/basetool.env | tail -1)"
sudo --preserve-env=TLS_STORE_PASSWORD -u basetool podman run --rm -i --user 0 -e TLS_STORE_PASSWORD \
  --entrypoint sh -v /etc/basetool/secrets/tls:/work "${IMG}" -s -- --out /work \
  --service backend=dns:backend,dns:localhost,ip:127.0.0.1 \
  --service frontend=dns:frontend,dns:localhost,ip:127.0.0.1 \
  --service ingest=dns:ingest,dns:localhost,ip:127.0.0.1 \
  --service keycloak=dns:keycloak,dns:localhost,ip:127.0.0.1 \
  < /opt/basetool/scripts/mint-internal-tls.sh

# 2c. The old shared certificate as a second anchor in the internal truststore (removed in step 4).
cp /etc/basetool/monitoring/certs/basetool-ca.crt /etc/basetool/secrets/tls/legacy-shared.crt
sudo --preserve-env=TLS_STORE_PASSWORD -u basetool podman run --rm --user 0 -e TLS_STORE_PASSWORD \
  --entrypoint keytool -v /etc/basetool/secrets/tls:/work "${IMG}" \
  -importcert -noprompt -alias legacy-shared -file /work/legacy-shared.crt \
  -keystore /work/truststore.p12 -storepass:env TLS_STORE_PASSWORD
unset TLS_STORE_PASSWORD
#     This in-place write works only HERE, while the minted store is still basetool-owned. From 2d on it is
#     root:root 0644, and root in the rootless container is basetool on the host: any later keytool write
#     (step 4, its rollback, a rotation) goes through an basetool-owned working copy -- see step 4.

# 2d. Ownership: app keystores readable by the app group (10001), Keycloak's by its uid (1000), all
#     by basetool for the backup helper; the truststore and the CA hold no key.
chown root:$((B + 10001 - 1)) /etc/basetool/secrets/tls/backend.p12 /etc/basetool/secrets/tls/frontend.p12 /etc/basetool/secrets/tls/ingest.p12
chown root:root /etc/basetool/secrets/tls/keycloak.p12
chmod 0640 /etc/basetool/secrets/tls/backend.p12 /etc/basetool/secrets/tls/frontend.p12 /etc/basetool/secrets/tls/ingest.p12 /etc/basetool/secrets/tls/keycloak.p12
setfacl -m u:basetool:r /etc/basetool/secrets/tls/backend.p12 /etc/basetool/secrets/tls/frontend.p12 /etc/basetool/secrets/tls/ingest.p12
setfacl -m u:$((B + 1000 - 1)):r -m u:basetool:r /etc/basetool/secrets/tls/keycloak.p12
chown root:root /etc/basetool/secrets/tls/truststore.p12 /etc/basetool/secrets/tls/ca.crt /etc/basetool/secrets/tls/legacy-shared.crt
chmod 0644 /etc/basetool/secrets/tls/truststore.p12 /etc/basetool/secrets/tls/ca.crt /etc/basetool/secrets/tls/legacy-shared.crt
restorecon -RF /etc/basetool/secrets/tls
ls -l /etc/basetool/secrets/tls; getfacl -p /etc/basetool/secrets/tls/keycloak.p12

# 2e. The edge, Prometheus and blackbox anchor: the new CA AND the old certificate.
cat /etc/basetool/secrets/tls/ca.crt /etc/basetool/secrets/tls/legacy-shared.crt > /etc/basetool/monitoring/certs/basetool-ca.crt
restorecon -F /etc/basetool/monitoring/certs/basetool-ca.crt
${UCTL} restart edge.service prometheus.service blackbox-exporter.service

# 2f. Nothing for the Keycloak SPI precheck: it trusts truststore.p12 (2c) through the keycloak
#     unit's mount -- see "Step 2f" below.
```

Expected: the mint prints `The CA key no longer exists.`; `ls` shows `backend.p12 ca.crt
frontend.p12 ingest.p12 keycloak.p12 legacy-shared.crt truststore.p12`; the edge still serves the
app (it verifies the unchanged upstreams against the old certificate in the bundle). **Rollback:**
put the old certificate back into `basetool-ca.crt` (`cp /etc/basetool/secrets/tls/legacy-shared.crt
/etc/basetool/monitoring/certs/basetool-ca.crt`), restart the same three units; `/etc/basetool/secrets/tls`
may stay, nothing mounts it yet.

#### Step 2f — the Keycloak SPI precheck's truststore

Nothing to do. The account-existence precheck (REQ-SEC-022) calls the backend from inside Keycloak
and trusts it through the CA-only internal truststore: the keycloak unit mounts
`/etc/basetool/secrets/tls/truststore.p12` at `/run/secrets/internal-truststore.p12`, and
`docker-compose.yml` fixes `KRT_BACKEND_TRUSTSTORE_PATH` to that path and
`KRT_BACKEND_TRUSTSTORE_PASSWORD` to the apps' expression for the same store
(`INTERNAL_TLS_TRUSTSTORE_PASSWORD`, else `SERVER_SSL_KEY_STORE_PASSWORD`; ADR-0051 amendment). The
trust this rollout widens in 2c and narrows in 4b therefore reaches the precheck as it reaches the
apps, once keycloak restarts.

Verify after any keycloak restart (read-only):

```bash
${UPOD} exec keycloak ls /run/secrets      # internal-truststore.p12 and keystore.p12
journalctl CONTAINER_NAME=keycloak --since -5m -o cat | grep -c 'Failed to load the backend truststore'   # 0
```

A start that cannot read the store also fires the Loki alert `KeycloakBackendTruststoreUnreadable`
for 30 minutes.

> [!note] What this step used to be
> On production on 2026-09-25 this step found that the store `basetool.env` named had never
> existed — the precheck had failed open for at least seven days — and built one by hand:
> `/etc/basetool/secrets/backend-truststore.p12` (aliases `backend` and `internal-ca`), mounted by
> the hand-installed drop-in `keycloak.container.d/50-backend-truststore.conf`. That drop-in was
> later lost with nothing to notice it, and the precheck failed open again until the managed mount
> replaced both. What is left of them on a host goes with the
> [one-time cleanup](#one-time-cleanup-the-hand-built-precheck-truststore).

### Step 3 — serve the new certificates

Merge and promote the follow-up release that bakes the step-2 files into the units (`PATH_VARS`) —
**only after step 2 has put every file in place**. The `deploy.sh` mount pre-flight reads the units
already installed at the start of the tick, not the incoming ones, so it does **not** refuse this
release before applying it: a missing file makes the containers fail to start and the health gate
roll the release back (and later ticks then refuse it). Check the files by hand first
(`ls -l /etc/basetool/secrets/tls/`). The deploy recreates backend, frontend, ingest and Keycloak on their own leaves; the
truststore still carries the old certificate, so the restart order does not matter.

Verify:

```bash
for svc in backend:11261 frontend:18081 ingest:11262 keycloak:18443; do
  n=${svc%%:*}; IP=$(${UPOD} inspect "$n" --format '{{range .NetworkSettings.Networks}}{{.IPAddress}} {{end}}' | awk '{print $1}')
  echo "== $n"; sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} podman unshare --rootless-netns \
    openssl s_client -connect "${IP}:${svc##*:}" -servername "$n" -verify_hostname "$n" \
    -CAfile /etc/basetool/secrets/tls/ca.crt -verify_return_error </dev/null 2>&1 | grep -E 'Verification|subject='
done
for n in backend frontend ingest; do journalctl CONTAINER_NAME="$n" --since -10m -o cat; done \
  | grep -iE 'PKIX|No subject alternative|certificate_unknown' || echo "no TLS errors"
curl -fsS https://profit-base.online/auth/realms/basetool/.well-known/openid-configuration >/dev/null && echo OK
```

Expected: `Verification: OK` against **the CA alone**, and each `subject=` names its own service.
*(Changed 2026-09-25: the log check reads the journal instead of `podman logs`. The 1.11.0 runbook
§9 saw `podman logs` return nothing for the Quadlet containers in one context, and a grep over
empty input prints "no TLS errors" just the same.)*

**On production** this step arrived with **v1.12.0** on 2026-09-25 (promote run 36168223771 at
17:39 UTC, the deploy 17:38–17:44 UTC): all four services `Verification: OK` against `ca.crt` with
`-verify_hostname`, each on its own leaf, the apps on the CA-only truststore.

**kcadm after step 3**: the documented kcadm session trusts `/run/secrets/keystore.p12` inside the
keycloak container, which from step 3 on is Keycloak's own leaf keystore. The keycloak unit also
mounts the CA-only internal truststore at `/run/secrets/internal-truststore.p12`, the fallback
anchor should that fail —
[`keycloak/README.md` → *Runbook — a kcadm session on the production container*](../keycloak/README.md#runbook--a-kcadm-session-on-the-production-container).
**Rollback:** re-promote the previous release (the old units mount the shared keystore, which is
untouched and still trusted by every client).

### Step 4 — drop the old certificate

Once step 3 has run without TLS errors (the plan said a day; production did it the same evening, see
below). The store step 4 edits is **root-owned** by then — `truststore.p12` since 2d — and root
inside the rootless container is `basetool` on the host, so `keytool` cannot write it in place. It
is edited on a `basetool`-owned working copy and `install`ed back. Do all file changes first and
restart once at the end: the restart of keycloak and the apps is a ~2-minute full outage, and one
is enough.

```bash
T=/etc/basetool/secrets/tls; S=$(date +%Y%m%d-%H%M%S)
IMG=$(${UPOD} container inspect backend --format '{{.ImageName}}')

# 4a. Backups beside the originals -- the rollback below, and the basis of a release rollback.
cp -p "$T/truststore.p12" "$T/truststore.p12.backup-$S"
cp -p /etc/basetool/monitoring/certs/basetool-ca.crt "/etc/basetool/monitoring/certs/basetool-ca.crt.backup-$S"

# 4b. The internal truststore: delete legacy-shared on a working copy, check, install back.
W=$(mktemp -d /etc/basetool/secrets/.tls-trust.XXXXXX)
cp "$T/truststore.p12" "$W/"; chown -R basetool:basetool "$W"; chmod 0700 "$W"
export TLS_STORE_PASSWORD="$(sed -n 's/^SERVER_SSL_KEY_STORE_PASSWORD=//p' /etc/basetool/basetool.env | tail -1)"
sudo --preserve-env=TLS_STORE_PASSWORD -u basetool podman run --rm --user 0 -e TLS_STORE_PASSWORD \
  --entrypoint keytool -v "$W":/work "${IMG}" \
  -delete -alias legacy-shared -storetype PKCS12 -keystore /work/truststore.p12 -storepass:env TLS_STORE_PASSWORD
sudo --preserve-env=TLS_STORE_PASSWORD -u basetool podman run --rm --user 0 -e TLS_STORE_PASSWORD \
  --entrypoint keytool -v "$W":/work "${IMG}" \
  -list -storetype PKCS12 -keystore /work/truststore.p12 -storepass:env TLS_STORE_PASSWORD   # one entry: ca
unset TLS_STORE_PASSWORD
install -o root -g root -m 0644 "$W/truststore.p12" "$T/truststore.p12"
restorecon -F "$T/truststore.p12"
rm -rf "$W"

# 4c. Nothing for the Keycloak SPI precheck: it trusts truststore.p12 (4b) through the keycloak
#     unit's mount, and the restart in 4e loads it.

# 4d. The edge, Prometheus and blackbox anchor: the CA alone.
install -m 0644 "$T/ca.crt" /etc/basetool/monitoring/certs/basetool-ca.crt
restorecon -F /etc/basetool/monitoring/certs/basetool-ca.crt
grep -c 'BEGIN CERTIFICATE' /etc/basetool/monitoring/certs/basetool-ca.crt    # 1

# 4e. Restart. One combined job: systemd orders it along Requires= and restarts each unit once.
${UCTL} restart edge.service prometheus.service blackbox-exporter.service
${UCTL} restart keycloak.service backend.service ingest.service frontend.service   # ~2 min full outage
systemctl start basetool-cert-expiry.service      # the metric now reports the CA's own expiry
```

Verify: the step-3 loop again (`Verification: OK` for all four against `ca.crt`), no
`PKIX|No subject alternative|certificate_unknown` in the app logs,
`journalctl CONTAINER_NAME=keycloak --since -5m -o cat | grep -c 'Failed to load the backend truststore'`
is `0`, the edge serves the app, and in Prometheus
`basetool_certificate_expiry_timestamp_seconds{path=~".*/basetool-ca.crt"}` carries
`subject="CN=Profit Basetool internal CA,…"`.

> [!warning] As run on production, 2026-09-25 17:58–18:03 UTC — and why this step was rewritten
> This step used to run `keytool -delete -alias legacy-shared -keystore
> /work/truststore.p12` directly against `-v /etc/basetool/secrets/tls:/work`. On production that failed
> with `keytool error: java.io.FileNotFoundException: /work/truststore.p12 (Permission denied)`:
> 2d had made the store `root:root 0644`, and the container's root is `basetool` on the host. The rest of
> the step went through — the three backups (two in the box below; the third, of the hand-built SPI
> store, goes with the [one-time cleanup](#one-time-cleanup-the-hand-built-precheck-truststore)),
> `basetool-ca.crt` with one anchor, the then hand-built SPI truststore down to `internal-ca` on a
> working copy, the edge/Prometheus/blackbox restart
> and one combined `${UCTL} restart keycloak.service backend.service ingest.service frontend.service`.
> That restart cost the edge's maintenance page **74, 121 and 7** 5xx answers per minute over
> 17:58–18:00. At 18:01 the truststore was redone exactly as 4b above (`-list` showed only `ca`),
> followed by `${UCTL} restart backend.service ingest.service frontend.service` (18:01:47–18:03:36)
> — a second outage of about two minutes that the order above avoids. `basetool-cert-expiry` then
> reported the CA (`CN=Profit Basetool internal CA`, expiring 2036).

From here on, **the old `keystore.p12` is no longer a trust anchor anywhere**, and since step 3 no
unit mounts it any more (the step-3 release also moved the REQ-OPS-022 `/run/secrets/truststore.p12`
mount onto the CA-only truststore), so no container holds the old key. **Leave the file in place**
anyway: it is what the rollback of step 3 — the previous release — mounts. Confirm the next nightly
backup carries `config/internal-tls.tar`.

**Rollback:** `install -o root -g root -m 0644` each `*.backup-$S` file from 4a back over its
original, `restorecon -F` each, and restart as in 4e. Without the backups: re-import
`legacy-shared.crt` into `truststore.p12` on a working copy as in 4b (copy the `.crt` into `$W`
too; `-importcert -noprompt -storetype PKCS12 -alias … -file /work/…`), rebuild the bundle as in
2e, restart the same units.

> [!important] A release rollback to 1.11.0 or older needs the old certificate trusted again first
> 1.11.0's units mount the shared `keystore.p12`
> as every service's identity again, and after step 4 nothing trusts it: the edge, Prometheus and
> blackbox would refuse every upstream. **And the Discord duplicate-account precheck fails open,
> silently** (REQ-SEC-022) — as on a rollback to any release from before keycloak's managed
> truststore mount: such a keycloak unit mounts no truststore for the precheck, and after the
> [one-time cleanup](#one-time-cleanup-the-hand-built-precheck-truststore) `basetool.env` names
> none, so Keycloak's call to the backend fails its handshake. No outage; the guard stops working
> until a release with the mount is back, and the only signal is the `Account-existence probe could
> not reach the backend` `WARN` per first login. **Before** `promote.yml -f version=1.11.0`, undo
> step 4 as in its rollback above:
>
> 1. `legacy-shared` back into `/etc/basetool/secrets/tls/truststore.p12`, so services still on 1.12.0
>    during the lock-step restarts accept those already back on the shared certificate;
> 2. the old certificate back into `basetool-ca.crt` (edge, Prometheus, blackbox restarted).
>
> Production's step-4 backups are `/etc/basetool/secrets/tls/truststore.p12.backup-20260925-175805`
> and `/etc/basetool/monitoring/certs/basetool-ca.crt.backup-20260925-175805` (plus
> `/etc/basetool/basetool.env.backup-20260925-175805-step4`). A rollback to **1.10.0 or older** also needs
> `REDIS_DEFAULT_USER` back on ([The Redis ACL](../deployment.md#the-redis-acl)) and the frontend client back to
> public (`--frontend-client public --apply` through a new provisioner session,
> [`OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md`](../archive/OAUTH2_CONFIDENTIAL_CLIENT_MIGRATION.md)) — then promote.

**Rotation after the rollout** is a re-mint: all leaves and the CA together, into a fresh directory,
then the same widening (old CA as second anchor) → switch → narrowing. No single leaf can be
re-issued, by design — the CA key is gone. The ownership trap holds here too: `keytool` may write
in place only into a directory and stores that are still `basetool`-owned, as the fresh mint's are
before its 2d-style `chown`; every edit of a store that is already root-owned — the narrowing —
goes through a working copy as in 4b. The Keycloak precheck trusts the same `truststore.p12`, so a
rotation needs no step of its own for it; keycloak restarts with the apps.

### One-time cleanup: the hand-built precheck truststore

Once per host, after the first deploy of the release whose keycloak unit mounts the internal
truststore (ADR-0051 amendment; that deploy restarts keycloak, and with it the app). The precheck
then reads `/run/secrets/internal-truststore.p12`, and three leftovers of the hand-built setup are
obsolete — nothing reads them:

- `/etc/basetool/secrets/backend-truststore.p12` and its backups (on production
  `backend-truststore.p12.backup-20260925-175805`);
- the drop-in `keycloak.container.d/50-backend-truststore.conf`, where it still exists (production
  had already lost it);
- the `KRT_BACKEND_TRUSTSTORE_PATH` / `KRT_BACKEND_TRUSTSTORE_PASSWORD` lines in
  `/etc/basetool/basetool.env`. `env.d/keycloak.env` takes both from its template
  (`quadlet/env.d/keycloak.env.tmpl`), so removing them changes no rendered file and needs no
  restart.

**Every step after the read-only first one is a production write and needs @greluc's explicit yes,
in chat, per step** ([`production-host-access.md`](../agents/production-host-access.md)). As root on
the host, with the prelude of this section:

```bash
# 1. Read-only: the release is live and keycloak loaded the internal truststore at its last start.
grep -c '^Volume=/etc/basetool/secrets/tls/truststore.p12:/run/secrets/internal-truststore.p12:ro$' \
  /etc/containers/systemd/users/${BASETOOL_UID}/keycloak.container                          # 1
grep -c '^KRT_BACKEND_TRUSTSTORE_PATH=/run/secrets/internal-truststore.p12$' /etc/basetool/env.d/keycloak.env   # 1
SINCE=$(${UCTL} show keycloak.service -p ActiveEnterTimestamp --value); echo "$SINCE"      # the deploy's restart
journalctl CONTAINER_NAME=keycloak --since "$SINCE" -o cat | grep -c 'Failed to load the backend truststore'   # 0
ls -l /etc/basetool/secrets/backend-truststore.p12* /etc/containers/systemd/users/${BASETOOL_UID}/keycloak.container.d/
grep -c '^KRT_BACKEND_TRUSTSTORE_' /etc/basetool/basetool.env       # counts only; never print the lines

# 2. The drop-in, where it still exists -- before the store, so no later start mounts a missing file.
D=/etc/containers/systemd/users/${BASETOOL_UID}/keycloak.container.d
if [ -e "$D/50-backend-truststore.conf" ]; then rm "$D/50-backend-truststore.conf" && ${UCTL} daemon-reload; fi

# 3. The obsolete store and its backups.
rm -f /etc/basetool/secrets/backend-truststore.p12 /etc/basetool/secrets/backend-truststore.p12.backup-*

# 4. The two basetool.env lines, with a backup beside the file.
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
"${EDITOR:-vi}" /etc/basetool/basetool.env      # delete the KRT_BACKEND_TRUSTSTORE_PATH and _PASSWORD lines
stat -c '%U:%G %a' /etc/basetool/basetool.env       # deploy:deploy 640; chown deploy:deploy and chmod 0640 when an editor changed it
sudo -u deploy /opt/basetool/scripts/render-env-d.py --check \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
```

Step 1 must show `1`, `1` and `0` before anything is removed: a missing `1` means the release is
not deployed yet, and a nonzero count means keycloak cannot read the internal truststore — fix that
first (the `KeycloakBackendTruststoreUnreadable` description lists the checks). A running keycloak
keeps a removed drop-in's mount until its next restart, which then starts without it.

Verify: `ls /etc/basetool/secrets/backend-truststore.p12* "$D/50-backend-truststore.conf"` finds
nothing, `grep -c '^KRT_BACKEND_TRUSTSTORE_' /etc/basetool/basetool.env` is `0`, and
`render-env-d.py --check` reports every file matching (exit `0`) — the removal changed nothing
keycloak reads. **Rollback:** move the `basetool.env` backup back; the removed store and drop-in
are not restored, because nothing reads them. A rollback to a release from before the managed
mount runs the precheck without a truststore (fail-open, see the box above).

---

## Internal keystore and certificate rotation

> [!note] Applies to the **shared** keystore, i.e. until step 3 of
> [*Internal TLS: per-service certificates from a private CA*](#internal-tls-per-service-certificates-from-a-private-ca)
> has run. Afterwards a rotation is a re-mint (the last paragraph of that section). **Production
> is past that point** since 2026-09-25 (step 3 with v1.12.0, step 4 the same evening): there, this
> section describes only the file a rollback to 1.11.0 or older would mount again.

The shared `/etc/basetool/secrets/keystore.p12` is the internal TLS identity of backend, frontend,
ingest and Keycloak, **and** their truststore: frontend and ingest pin it to call the backend, the
backend pins it to call Keycloak, the edge verifies every upstream against its public half
(`/etc/basetool/monitoring/certs/basetool-ca.crt`), and so do Prometheus and the blackbox exporter. So a
rotation is one coordinated change, and **every consumer has to restart**: a JVM left on the old
certificate fails with `PKIX path building failed`, and an edge left on the old CA answers every
request with the maintenance page.

Its SAN must carry every name a peer dials: `backend`, `frontend`, `ingest`, `keycloak`, plus
`localhost` and `127.0.0.1`. The backend keeps hostname verification on for the Keycloak admin
call, so a keystore without `dns:keycloak` breaks the user sync. Keycloak serves HTTPS only
(`--http-enabled=false`); its management port 9000 stays plain HTTP on container loopback for the
healthcheck.

**When:** before `SelfSignedCertificateExpiring` (90 days out; `basetool-cert-expiry` reads
`basetool-ca.crt` daily), or at once after a suspected key compromise. It is a short outage of the
whole app — schedule it.

The host has no JDK; `keytool` runs from the backend image, rootless, with the password taken from
`basetool.env` through the environment rather than the command line:

```bash
cd /
BASETOOL_UID=$(id -u basetool); B=$(grep '^basetool:' /etc/subuid | cut -d: -f2)
UCTL="sudo -u basetool XDG_RUNTIME_DIR=/run/user/${BASETOOL_UID} systemctl --user"; UPOD="sudo -u basetool podman"

# 1. No deploy tick in between.
systemctl stop basetool-deploy.timer && flock /run/lock/basetool-deploy.lock true

# 2. Keep the old keystore as the rollback, and clear the name (keytool refuses an existing alias).
install -m 0600 -o root -g root /etc/basetool/secrets/keystore.p12 /etc/basetool/secrets/keystore.p12.bak
rm -f /etc/basetool/secrets/keystore.p12

# 3. Generate. --user 0 in a rootless container is `basetool` on the host, which owns /etc/basetool/secrets.
IMG=$(${UPOD} container inspect backend --format '{{.ImageName}}')
export KS_PW="$(sed -n 's/^SERVER_SSL_KEY_STORE_PASSWORD=//p' /etc/basetool/basetool.env | tail -1)"
sudo --preserve-env=KS_PW -u basetool podman run --rm --user 0 -e KS_PW --entrypoint keytool \
  -v /etc/basetool/secrets:/work "${IMG}" \
  -genkeypair -alias basetool -storetype PKCS12 -keystore /work/keystore.p12 \
  -storepass:env KS_PW -keyalg RSA -keysize 2048 -validity 3650 \
  -dname "CN=basetool, OU=Profit Basetool, O=DAS KARTELL, C=DE" \
  -ext "san=dns:localhost,ip:127.0.0.1,dns:backend,dns:frontend,dns:ingest,dns:keycloak"
unset KS_PW

# 4. Ownership for the containers (app group 10001, keycloak 1000 by ACL) and the backup helper (basetool).
chown root:$((B + 10001 - 1)) /etc/basetool/secrets/keystore.p12
chmod 0640 /etc/basetool/secrets/keystore.p12
setfacl -m u:$((B + 1000 - 1)):r -m u:basetool:r /etc/basetool/secrets/keystore.p12
restorecon -F /etc/basetool/secrets/keystore.p12
getfacl -p /etc/basetool/secrets/keystore.p12          # group::r--, user:100999:r--, user:basetool:r--, mask::r--

# 5. Re-export the public half (openssl prompts for the password; add -legacy after `pkcs12`
#    if OpenSSL 3 rejects the keytool-made file). Confirm the SAN.
openssl pkcs12 -in /etc/basetool/secrets/keystore.p12 -clcerts -nokeys \
  | openssl x509 -out /etc/basetool/monitoring/certs/basetool-ca.crt
chmod 0644 /etc/basetool/monitoring/certs/basetool-ca.crt
restorecon -F /etc/basetool/monitoring/certs/basetool-ca.crt
openssl x509 -in /etc/basetool/monitoring/certs/basetool-ca.crt -noout -subject -enddate -ext subjectAltName

# 6. Restart every consumer; each blocks until healthy.
${UCTL} restart keycloak.service backend.service ingest.service frontend.service edge.service   # a full outage (Requires=)
${UCTL} restart prometheus.service blackbox-exporter.service
systemctl start basetool-cert-expiry.service          # re-read the certificate files now, not at 03:40

# 7. Verify, then resume.
curl -fsS https://profit-base.online/auth/realms/basetool/.well-known/openid-configuration >/dev/null && echo OK
${UPOD} logs --since 5m backend | grep -iE 'PKIX|subject alternative|fetch users from keycloak' || echo "no TLS errors"
systemctl start basetool-deploy.timer
```

Then run `check-conformance.py --ssh greluc@<host> --sudo --only scrape-targets-up --only
containers-running` from the workstation. The monitoring-side follow-ups — Grafana's own
certificate, the `blackbox-internal-tls` probes, what to check in the meta-monitoring dashboard —
are in [`monitoring/README.md`](../../monitoring/README.md). Keycloak's Discord precheck has no store
of its own to rebuild: a release with the managed keycloak mount points it at the internal
truststore ([Step 2f](#step-2f--the-keycloak-spi-prechecks-truststore)).

**Rollback:** move `keystore.p12.bak` back, repeat steps 4–6. The next nightly backup captures the
new keystore; restic does not carry POSIX ACLs, so a restore re-applies step 4 by hand.

---

### Internal JWKS for the backend

The backend can fetch the keys that sign access tokens from the **internal** Keycloak
(`https://keycloak:18443`, over `net-backend-keycloak` and the pinned `keycloak-trust` bundle)
instead of through the public edge (REQ-SEC-024, ADR-0073). `iss` is still checked against the
public issuer, so tokens do not change. Until 2026-09-23 `application-prod.yml` read the variable but
nothing passed it to the container, so this could not be switched on in production; the release
carrying the wiring passes it **empty**, which keeps today's issuer-location decoder exactly.

> [!note] Applied on production 2026-09-25 (~15:38 UTC, #2038)
> Exactly as below: the `basetool.env` line, the render (only `env.d/backend.env` changed), the backend
> restart — healthy in 11 s. Afterwards no `JWKS` / `PKIX` / `No subject alternative` line, an
> authenticated `/api/v1/users/me` answered `200`, and no `401` followed.

**What changes when it is set:** the key fetch no longer hairpins through the edge, so an edge or
public-DNS blip can no longer fail token validation, and the accepted signature algorithms widen
from what the live JWKS advertises to the full asymmetric set. Members notice nothing. Only the
backend: the ingest gateway reads the same property but is on no network that reaches Keycloak.

**Precondition** (read-only): Keycloak's certificate names `keycloak` — it must already, because
the user sync verifies it (REQ-SEC-014); a failing daily sync would say so.

**Apply** (as root, from `/`; a production write, so it waits for the owner's yes):

```bash
cd /
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
printf 'BASETOOL_BACKEND_KEYCLOAK_JWK_SET_URI=https://keycloak:18443/auth/realms/basetool/protocol/openid-connect/certs\n' \
  >> /etc/basetool/basetool.env
grep -c '^BASETOOL_BACKEND_KEYCLOAK_JWK_SET_URI=' /etc/basetool/basetool.env                        # 1
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
grep '^KEYCLOAK_JWK_SET_URI=' /etc/basetool/env.d/backend.env    # ...=https://keycloak:18443/auth/realms/basetool/protocol/openid-connect/certs
${UCTL} restart backend.service                                   # blocks until healthy
```

**Verify:** sign in on the web app and load a page that calls the API (the mission list); the app
works and the backend log shows no `401` burst and no `JWKS` / `PKIX` / `No subject alternative`
line (`${UPOD} logs --since 10m backend 2>&1 | grep -iE 'jwk|PKIX|subject alternative'`).
`basetool_http_error_total{code="SERVICE_UNAVAILABLE"}` stays flat.

**Rollback:** delete the line from `basetool.env`, render `env.d/` again with the same command, restart the
backend. The variable then arrives empty and the issuer-location decoder is back.

### Internal Keycloak back-channel

`BASETOOL_KEYCLOAK_BACKCHANNEL_URI` moves the frontend's server-to-server Keycloak calls — token
(login and every refresh), JWKS, userinfo — and the `keycloak` health probe of frontend **and**
backend from the public edge onto the internal connector `https://keycloak:18443`, over the pinned
`keycloak-trust` bundle (REQ-SEC-087, ADR-0318). The browser redirects, the logout and the `iss`
check stay on the public issuer, so tokens and sessions do not change. The release carrying the
wiring passes it **empty**, which keeps today's discovery-based behaviour exactly.

> [!note] Applied on production 2026-10-24 (~17:17 UTC, v1.19.12)
> Exactly as below: the `.env` line (backup `.env.backup-20261024-171557`), the render (both
> `env.d` files carry the value), backend restarted 17:16:44 and frontend 17:17:15, both `healthy`.
> The frontend logged `Keycloak back-channel is internal` and neither service a TLS error. An owner
> sign-out and sign-in completed and the mission list loaded; in the edge log from 17:17:46 to
> 17:19:31 the browser's `logout`, `auth` and callback requests appear, no `…/token` request from
> any source, and from the host's own address only blackbox probes.

**What changes when it is set:** the frontend starts without contacting Keycloak, a login and a
token refresh no longer depend on the edge, and the edge's token rate limit sees browser traffic
only. Members notice nothing; sessions open before the restart refresh against the new endpoint,
because the stored client always takes the current registration (REQ-SEC-069). Not the ingest
gateway or Grafana: neither has a network to Keycloak, by design.

**Precondition** (read-only): the backend's JWKS already runs internally (*Internal JWKS for the
backend*), which proves that Keycloak's certificate names `keycloak` and that the internal
truststore pins it; the frontend mounts the same truststore (`INTERNAL_TLS_TRUSTSTORE`).

**Apply** (as root, from `/`; a production write, so it waits for the owner's yes):

```bash
cd /
cp -p /etc/basetool/basetool.env /etc/basetool/basetool.env.backup-$(date +%Y%m%d-%H%M%S)
printf 'BASETOOL_KEYCLOAK_BACKCHANNEL_URI=https://keycloak:18443/auth/realms/basetool\n' >> /etc/basetool/basetool.env
grep -c '^BASETOOL_KEYCLOAK_BACKCHANNEL_URI=' /etc/basetool/basetool.env                            # 1
sudo -u deploy /opt/basetool/scripts/render-env-d.py \
  --env /etc/basetool/basetool.env --templates /opt/basetool/quadlet/env.d --out /etc/basetool/env.d
grep '^KEYCLOAK_BACKCHANNEL_URI=' /etc/basetool/env.d/frontend.env /etc/basetool/env.d/backend.env
${UCTL} restart backend.service                                   # blocks until healthy
${UCTL} restart frontend.service                                  # blocks until healthy
```

**Verify:** the frontend log carries `Keycloak back-channel is internal` once
(`journalctl --since -10min CONTAINER_NAME=frontend -o cat | grep 'back-channel is internal'`) and
no `PKIX` / `No subject alternative` line. Sign out, sign in, load the mission list: the login
completes and the page loads.

In the edge access log, the frontend's calls disappear from the host's own address, which is where
every hairpinned container call arrives (arc42 §11.5a). Group those calls by path and user agent,
over a window that starts after the frontend restart:

```bash
IP4=$(ip -4 -o addr show scope global | awk '{print $4}' | cut -d/ -f1 | head -1)
journalctl --since -15min CONTAINER_NAME=edge -o cat | awk -v s="$IP4" '$1==s' \
  | grep -E '"(GET|POST) /auth/realms/basetool/(protocol/openid-connect/(token|certs|userinfo)|\.well-known)' \
  | awk -F'"' '{split($2,r," "); p=r[2]; sub(/\?.*/,"",p); print r[1], p, "|", $6}' \
  | sort | uniq -c | sort -rn
```

| user agent | caller | after the switch |
| --- | --- | --- |
| `ReactorNetty/…` on `…/token` | frontend token grants | **gone** |
| `Blackbox-Exporter/…` on the discovery document | the external probes | stays, by design |
| `Java-http-client/…` on `…/token`, `Java/…` on `…/certs` | the ingest gateway's service-account grant and JWKS | stays: the gateway has no network to Keycloak (REQ-SEC-087) |

Measured on production before the switch, over six hours: 52 `ReactorNetty` token grants,
720 blackbox probes, one Java token grant and one Java certs fetch. A `ReactorNetty` line after the
restart means the frontend still runs on the issuer — check that `KEYCLOAK_BACKCHANNEL_URI`
reached `env.d/frontend.env`. `FrontendLoginBroken` and `IdentityProviderUnavailable` stay silent,
and `basetool_login_total{outcome="success"}` keeps counting.

**Rollback:** delete the line from `basetool.env`, render `env.d/` again with the same command, restart
backend and frontend. The variable then arrives empty and discovery against the public issuer is
back; the public-name alias (ADR-0196) is what makes that path work, so it stays on the host until
the back-channel has run for a release.
