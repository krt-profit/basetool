> **Archived 2026-12-07.** Doc type: Historical record — frozen, kept as a record and no longer updated. Commands and states below describe the hosts and the code as they were.
>
> **Current truth:** [`deployment.md`](../deployment.md) → *Moving a host from haproxy to the
> host-network edge* and *Internal keystore and certificate rotation*. Index of the archive:
> [`README.md`](README.md).
>
> Translated from the German original the operator executed on 2026-12-07. The `.\rollout\` helper
> scripts and state files it calls lived only on the operator's workstation and are not in the
> repository. Details of the hosts' private networks and of the workstation are left out: values
> such as fingerprints read "(noted at the time)", and `TESTING_HOST` stands for the testing host's
> domain. Tracing stays off on production until #3970.

# Runbook: ADR-0439 on testing and production (internal mTLS 1.3, edge in the host network, HTTP/3)

As of 2026-12-07. PR #3961 is merged (merge commit `f507d2945`, 09:03 UTC), and `release-images`
for it is green. The rollout issue is #3962. This runbook carries out the repository runbook
`docs/deployment.md` → *Moving a host from haproxy to the host-network edge* (steps 1–10 and the
acceptance) command by command.

**Testing status (Dec 7, 14:30):**
- The window is through: the deploy of `0cf8fe1bc` (with fix #3964) succeeded at 13:37, and so did
  TF13a–TF16.
- The acceptance TA1–TA4 ran once. Its findings, and which of them come from testing sitting behind
  a reverse proxy, are in section 3.
- At 14:00 the testing host was rebooted. After that, TA1, TA2, TA2a, TA3–TA3b and TA4 ran (until
  14:40). Everything is expected or due to the reverse proxy, except one thing:
  `basetool-edge-firewall-metrics.service` never ran (`Permission denied`).
- The fix for it: PR #3967, merged as `2f0ba1087`. TA4a rolled it out on testing; the deploy at
  15:25 accepted `2f0ba1087` as one release.
- After that, TA1–TA4 were accepted on `2f0ba1087` (15:40). The collector runs as `deploy`: all
  four chains loaded, 12 listeners of the edge, 0 foreign ones. All other alerts were already firing
  before the survey. You then confirmed TA5: **testing is accepted.**
- The fix of the Redis checks is merged (PR #3965, `cd5d35c48`); TA2a confirmed it on testing.

**Production status (Dec 7, 16:15):**
- Release `v1.28.0` is published (15:54 UTC, tag on `f7f4732ef`). It differs from `2f0ba1087` only
  in the changelog and the SBOMs (P0a), and `release-images` is green (P1).
- The promote run
  [47862978813](https://github.com/krt-profit/basetool/actions/runs/47862978813) for `1.28.0` with
  `host_scripts_installed=true` is waiting for the approval for `production`. **Approve only in
  PF9**, that is after PF3 (timer off) and PF8 (`0 differ`). Before that, the prod timer would get
  1.28.0 as its target, on a host without the new TLS set and without the new host scripts.
- The run before it (47862737404), without this confirmation, failed at the host-script gate, as
  expected.
- P2 (443/udp in the Hetzner firewall) is done.
- P3–P13 are through, everything as expected. Noted:
  - **old prod CA**: fingerprint (noted at the time); running revision `268d274dd` = v1.27.10;
  - **new prod CA**: fingerprint (noted at the time), valid until 2027-12-07; different from the
    testing CA (noted at the time);
  - **prod bundle**: sha256 (noted at the time); `600` on the host, deleted locally;
  - P13: only the old Grafana pair, `internal-tls-file-modes` passed.
- P13a–P13f are through. `remove-ca-key.sh` found 0 keys of the internal CA (every PEM file on the
  host checked), P13c only the Grafana pair. `/root/basetool-migration` existed on production too:
  four tars (edge volumes, container configuration) and old copies of `basetool.env` and
  `backup.env`, but no `.p12`, `.pfx` or `.jks`. Nothing referenced the folder, and it is destroyed.

**Production window (Dec 7, from 17:20 UTC):**
- PF13, first deploy (17:20): the backend of 1.28.0 did not start (`SSL options cannot be
  specified with OTLP tracing`). Tracing is on in production, not on testing. Since #3961 the OTLP
  export uses the `monitoring-client` bundle with `enabled-protocols: TLSv1.3`, and Spring Boot
  rejects bundle options for OTLP. The automatic rollback failed on the ingest of v1.27.10: it
  fetches the Keycloak configuration through the edge, and the edge showed the maintenance page.
  Production was unreachable from outside from about 17:21 to 17:37 UTC.
- Resolution in the window: `MONITORING_TRACING_ENABLED=false` in `/etc/basetool/basetool.env`
  (permissions unchanged). The deploy at 17:33 succeeded. **Tracing is off in production** until a
  code fix gives OTLP a bundle without options. Then back to `true`.
- PF13a–c, PF14–PF16, PA1–PA5 and PA7 passed. The old monitoring certificates are gone, and
  `internal-ca-key-absent` passes. The timer is running again; its first run (17:48) reported
  `no change`. You confirmed PA6: **production is accepted** (Dec 7, 1.28.0).

T11 found two old keys on testing that do not come from this rollout:
- a `ca.key` of an earlier CA in `/etc/basetool/secrets`;
- the self-signed Grafana pair of v1.27.10.

Steps T11a–T11c and TF13a–TF13c clear both away (see there).

All helper scripts are tested locally:
- against a throwaway Rocky 10 container with throwaway keys (162 cases, including every abort and
  the rollback);
- with the real mint wrapper in Docker and the verifier (46 files, including tampered sets that it
  must reject);
- with `shellcheck`.

## How to use this runbook

- Everything runs from this PC in **PowerShell 7**:
  - the SSH aliases `basetool-test` and `basetool-prod` over the management VPN;
  - WSL for Ansible, `gh` for GitHub, Docker Desktop and Git for Windows (for the mint).
- **Every `powershell` block is exactly one command on one line.** Copy the whole block, paste it,
  press Enter, then check the output against **Expected**. Only then comes the next block.
- **Never paste two blocks at once.** Many commands ask for a password, and a password prompt
  swallows pasted follow-up lines. The prompts are:
  - `[sudo] password for …` from the host;
  - `BECOME password:` from Ansible;
  - `Password:` from the conformance check, locally, for your sudo password;
  - twice the store password during the mint (it is shown as `*`).
- If PowerShell shows `>>` after pasting, the line was incomplete: Ctrl+C and copy again.
- All paths are in single quotes. PowerShell substitutes nothing inside them, and the commands for
  the host reach `ssh` unchanged.
- **Stop** at `STOP`, `REFUSE`, `FAIL`, `PROBLEM`, `failed=1` or more, or at an `exit` other than
  0. Then do not go on; bring the output to me.
- There is no `<` character in any command here.
- `ssh -t` output has Windows line endings. That is harmless.

**Who does what:** you run every command. Every write step on a host happens only when you start
it. You give the approval of `promote.yml` for `production` in GitHub.

**The CA exists only here:** the mint creates the CA in the memory (tmpfs) of a container on this
PC and destroys its key at the end of the run. Only these reach a host:
- the leaf keys;
- `ca.crt`;
- `truststore.p12`.

Three things hold this in place:
- The verifier in the bundle rejects any extra file, a `ca.key` included (tested).
- `remove-ca-key.sh` searches the whole host for keys of an internal CA and destroys them without a
  copy before the window begins.
- `internal-ca-key-absent` checks it on the host.

## Helper files (all in `.\rollout\`)

| File | What it does | Does it change anything? |
|---|---|---|
| `Prepare-Rollout.ps1` | Fetches the files of a revision from the repository: controller tar, conformance check, mint wrapper and `state\<target>.json`. Checks that PR #3961 and the fixes are merged and that the revision contains them: testing #3964 and #3967, production also #3965. | only `state\` |
| `Invoke-Role.ps1` | Loads the revision into the WSL controller `~/basetool-run` and runs the role with `base`, `edge` or (rollback) `full`, as a dry run or applied. | `apply`: yes |
| `Invoke-HostScript.ps1` | Sends one of the host scripts via `ssh -t` to `sudo bash`, without copying it to the host. Shows its sha256 first. | depends on the script |
| `host-prep-read.sh` | Survey: roles, names, passwords (only whether set), firewall, current TLS files, running revision. Writes `~/adr0439-facts.env` without secrets. | no, only the facts file |
| `Mint-HostTls.ps1` | Creates the complete TLS set of a host, checks it offline and packs `state\<target>-adr0439-tls.tar`. | only `state\` |
| `remove-ca-key.sh` | Searches all local file systems for PEM keys and compares them with every CA certificate under `/etc/basetool` (except the old Grafana pair). `apply` destroys the hits with `shred -u`, without a copy. Refuses while a unit or a container reads the path. | `apply`: yes |
| `install-internal-tls.sh` | `plan` checks the bundle against the host. `apply` backs everything up, installs 46 files with owner, mode and ACL, and removes the four retired variables from `basetool.env`. | `apply`: yes |
| `deploy-timer.sh` | `pause`, `deploy`, `resume` or `status` of the deploy timer | yes, except `status` |
| `retire-old-certs.sh` | After the deploy, deletes the Grafana pair and the CA copies of v1.27.10 from `/etc/basetool/monitoring/certs`, without a copy, then the empty folder. Refuses while a container, a unit or the certificate collector reads the folder, or while Grafana does not yet read `secrets/tls/grafana.crt`. | `apply`: yes |
| `prometheus-web-tls.sh` | Step 10: puts the TLS half in front of `prometheus-web.yml`, checks the result with `promtool` and restarts Prometheus. | `apply`: yes |
| `Compare-HostScripts.ps1` | Compares the host scripts with the revision. | no |
| `Test-Conformance.ps1` | The conformance check of the revision, with the host's own names. Testing never falls back to the prod names. | no |
| `deploy-check.sh` | Last deploy run, containers, edge mode, ports, edge errors | no |
| `monitoring-check.sh` | Prometheus targets that are down, whether the edge firewall collector writes, and firing alerts, split into old ones (before the survey) and new ones | no |
| `Test-EdgeOutside.ps1` | From outside: HTTP/1.1, 2 and 3, TLS 1.2 and 1.3, TLS 1.1 refused, Alt-Svc, redirect from port 80, edge ports closed | no |
| `rollback-host.sh` | Restores the backup, recreates the certificates for v1.27.10 that `retire-old-certs.sh` deleted, and removes the redirect. | `apply`: yes |
| `cleanup-host.sh` | Deletes the backup, bundle and facts file on the host. | yes |

## Overview

| Phase | What happens | Does the host change? |
|---|---|---|
| 0 Prerequisites | Check the tools | no |
| 1 Prepare testing | Build files, survey, mint, bundle to the host, `plan`, destroy old CA keys, prepare the rollback, 443/udp for the testing host | two files in your home, old CA keys gone |
| 2 Testing window | Snapshot, backup, pause the timer, install, role `base`, promote, role `edge`, deploy, delete old certificates, timer on, Prometheus | yes |
| 3 Testing acceptance | Deploy, conformance, from outside, monitoring, browser | no |
| 4 Prepare production | as 1, plus release, Hetzner firewall and a dry run of the vulnerability gate | as 1 |
| 5 Production window | as 2, with `promote.yml` and your approval | yes |
| 6 Production acceptance | as 3, plus `edge-deny-probe.yml` | no |
| 7 Rollback | only if needed | yes |
| 8 Afterwards | Clean up | yes |

In the window, 80 and 443 are closed from `edge-apply` until the end of `deploy`, about 5–10
minutes. Between the install and the deploy, internal connections can fail, because services that
are already running read the new files at different times. That is what the window is for.

**Do not reboot a host during the window.** A reboot starts the paused deploy timer again.

---

## 0. Prerequisites (once, changes nothing)

```powershell
gh auth status
```

Expected: `Logged in to github.com`.

```powershell
docker version --format '{{.Server.Version}}'
```

Expected: a version number. Docker Desktop must be running.

```powershell
wsl -- bash -c 'test -f ~/basetool-run/ansible/inventory/hosts.yml && echo controller ok'
```

Expected: `controller ok`.

```powershell
ssh basetool-test 'hostname -s'
```

```powershell
ssh basetool-prod 'hostname -s'
```

Expected: the host name each time, without a password prompt.

---

## 1. Prepare testing (after the merge of #3961)

### T1 Build the files from the merge commit

Checks that #3961 is merged and that `release-images` is green for the merge commit:

```powershell
& '.\rollout\Prepare-Rollout.ps1' -Target testing
```

Expected:
- `release-images for <sha>: success (…)`;
- `controller-main-<sha>.tar`, `tools-testing\check-conformance.py` and `testing-mint\`;
- last,
  `state\testing.json: label main-<9 characters>, revision …, image version sha-<7 characters>`.

At `release-images has no green run … yet`, wait a few minutes and repeat the block.

**Already done on Dec 7:** T1 ran with `label main-f507d2945`, `image version sha-f507d29`. The
mint wrapper in the merge commit is byte-identical to the tested one. Repeating does no harm.

### T2 Point the Ansible controller at the merge commit

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action refresh
```

Expected: `controller now holds main-<sha> (<sha>); the previous tree is prev-before-…`.

### T3 Survey of the host (read-only, asks for sudo)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script host-prep-read.sh
```

Expected: at the end `SURVEY OK: no problem found` and `exit 0`. Along the way:
- `running revision: <9 characters>`: this is your rollback target. It goes into the facts file
  automatically.
- `haproxy: active/installed`, `nft table inet basetool_edge: absent` (the state before the window).
- `SERVER_SSL_KEY_STORE_PASSWORD: set`,
  `the current backend.p12 opens with SERVER_SSL_KEY_STORE_PASSWORD`.
- `-- current CA` with a fingerprint. Note it as **old testing CA**.
- `present:` for the retired variables. The install removes them, however many there are.

**Stop** at any `PROBLEM` line, especially at:
- `INTERNAL_TLS_TRUSTSTORE_PASSWORD differs …`: one mint password covers both stores.
- `the default zone opens 8080/8443 …` or `StrictForwardPorts=yes`: the role would refuse in the
  window.

### T4 Fetch the facts file

It holds only the role names of the database, the public host names and the running revision, no
passwords.

```powershell
scp basetool-test:adr0439-facts.env '.\rollout\state\testing-facts.env'
```

### T5 Delete the facts file on the host

```powershell
ssh basetool-test 'rm -f adr0439-facts.env'
```

### T6 Create the TLS set for testing (mint)

Asks twice, hidden, for the **testing store password**, that is the value of
`SERVER_SSL_KEY_STORE_PASSWORD` from your password manager. Paste it and press Enter. Takes 1–2
minutes.

```powershell
& '.\rollout\Mint-HostTls.ps1' -Target testing
```

Expected:
- `Database roles: BACKEND_DB_APP_USER=…, …`: the four roles of testing;
- in the verify part, 25 `ok` lines;
- `CA   sha256 …`: note it as **new testing CA**;
- `RESULT ok: 46 files verified, no CA key among them`;
- `sha256 …` of the bundle: note it as **testing bundle**;
- `The CA key no longer exists.`

At `the two entries are empty or differ`, nothing has happened: repeat the block. On an error in
the verify part:

```powershell
Remove-Item -Recurse -Force '.\rollout\state\testing-bundle'
```

and repeat T6. A new CA is correct then.

### T7 Bundle to the host

```powershell
scp '.\rollout\state\testing-adr0439-tls.tar' basetool-test:adr0439-tls.tar
```

### T8 Make the bundle readable only by you, and check

```powershell
ssh basetool-test 'chmod 0600 adr0439-tls.tar && stat -c "%a %U %n" adr0439-tls.tar .'
```

Expected: `600 <your login> adr0439-tls.tar` and below it `700 <your login> .` (your home). If the
home shows anything other than `700`, tell me. The bundle itself is still protected with 600.

### T9 Install plan (read-only, asks for sudo)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script install-internal-tls.sh -Mode plan
```

Expected:
- the `sha256` of the bundle equal to the **testing bundle** from T6;
- `RESULT ok: 46 files verified` (checked with the host's passwords and roles);
- `new CA sha256` equal to the **new testing CA**, `current CA sha256` equal to the **old testing
  CA**;
- 46 lines `new` or `replace`. `stays` lines are files that do not belong to the new set and stay
  untouched;
- `retired variables to remove: …`;
- `note: apply refuses while the timer is active (expected before the window)`;
- `PLAN OK: …` and `exit 0`.

At `PLAN REFUSED`: stop, bring the output to me.

### T10 Delete the local bundle

From here on, the leaf keys exist only on the host, in your home with mode 600. If anything is
missing later, you mint again.

```powershell
Remove-Item '.\rollout\state\testing-adr0439-tls.tar'
```

### T11 Baseline: no CA key on the host (read-only)

Asks locally once for your sudo password:

```powershell
& '.\rollout\Test-Conformance.ps1' -Target testing -Only internal-ca-key-absent, internal-tls-file-modes
```

Expected: `internal-tls-file-modes` passed. A failure there is a pre-existing finding that the
install fixes. Note it anyway.

`internal-ca-key-absent` fails before T11c, with two kinds of findings:
- `/etc/basetool/monitoring/certs/grafana.key: the private key of the internal CA in
  /etc/basetool/monitoring/certs/grafana.crt`: the self-signed Grafana pair of v1.27.10. It carries
  `CA:TRUE` because `openssl req -x509` sets that. Grafana needs it until the deploy; TF13b deletes
  it.
- Any other path is a real CA key. T11a–T11c destroy it.

On testing, on Dec 7, these were exactly `/etc/basetool/secrets/ca.key` and the Grafana pair.

### T11a Search for old CA keys (read-only)

Searches all local file systems for PEM keys and compares them with every CA certificate under
`/etc/basetool`. That can take a few minutes:

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script remove-ca-key.sh -Mode plan
```

Expected:
- under `internal CA certificates`, the fingerprints of the CA certificates with their paths;
- per finding, a line `CA KEY   <path> (owner mode, modified <time>)`, below it which certificate
  it belongs to. At least `/etc/basetool/secrets/ca.key`;
- no `CA KEY` for `grafana.key` and none under `/etc/basetool/secrets/tls/`;
- `PLAN OK: apply shreds N file(s) and keeps no copy`, `exit 0`.

Lines `encrypted, not compared` and `holds a private-key header but opens as no key` outside
`/etc/basetool` are only hints. Mostly they are scripts or test data that contain a key header as
text. Send them to me anyway.

At `REFUSE` (a unit or a container reads the path) or `PROBLEM`, **stop**.

### T11b Destroy old CA keys

**Irreversible.** The files are overwritten with `shred -u` and deleted, without a copy. Nothing
reads them, and a rollback does not need them, because a CA key only serves to issue. Copies in
older backups or snapshots of the testing host remain. They are worthless after the window, because
by then nobody trusts the old CA any more.

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script remove-ca-key.sh -Mode apply
```

Expected: the same `CA KEY` lines as in T11a, then per file `shredded <path>` and
`APPLY OK: N file(s) shredded; no private key of the internal CA is left on the local filesystems`,
`exit 0`. N must be the same number as in T11a.

### T11c Only the Grafana pair left (read-only)

```powershell
& '.\rollout\Test-Conformance.ps1' -Target testing -Only internal-ca-key-absent
```

Expected: `FAIL  internal-ca-key-absent` with **exactly one** finding,
`/etc/basetool/monitoring/certs/grafana.key: the private key of the internal CA in
/etc/basetool/monitoring/certs/grafana.crt`. If any other path shows up: **stop**.

### T12 Prepare the rollback

Builds the controller tar of the revision the host runs today (from the facts file):

```powershell
& '.\rollout\Prepare-Rollout.ps1' -Target testing -Rollback
```

Expected: `rollback target from the survey: …` and `state\testing-rollback.json: label …`.

### T13 443/udp for the testing host

Let **UDP 443** through to the testing host, on the same path as the existing TCP 443. Before the
window nothing answers there.

---

## 2. Testing window

### TF1 Snapshot (recommended)

Take a snapshot of the testing host, named `pre-adr0439`.

### TF2 Fresh backup

```powershell
ssh -t basetool-test 'sudo systemctl start basetool-backup.service && sudo tail -n 2 /var/log/basetool/backup.log'
```

Expected: `backup complete` with the current time. Note the time.

### TF3 Pause the deploy timer

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode pause
```

Expected: `PAUSED: the timer is stopped and no deploy runs`. If a deploy is running, the script
waits up to 20 minutes.

From here on: if something fails **before** TF4 reports `APPLY OK`, nothing on the host has
changed. Then TF14 (timer back on) is enough.

### TF4 Install the TLS set

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script install-internal-tls.sh -Mode apply
```

Expected:
- `backup /root/adr0439-backup-<time>.tar: … entries`;
- `installed 46 files`, `removed: …`;
- `APPLY OK: 46 files installed from the CA sha256 <new testing CA>`;
- `exit 0`.

What it means if it turns out differently:
- `APPLY REFUSED`: nothing was changed.
- `STOP: … did not land as planned`: continue with the rollback (section 7).

### TF5 Correct modes (read-only)

```powershell
& '.\rollout\Test-Conformance.ps1' -Target testing -Only internal-tls-file-modes
```

Expected: `PASS  internal-tls-file-modes`. The check for CA keys follows in TF13c, once the old
Grafana pair is gone.

### TF6 Role `base`, dry run

Asks for the become password:

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action base-check
```

Expected: changes to deploy scripts, monitoring and firewall, and `failed=0` in the `PLAY RECAP`.
The first line `log: …` names the log file in WSL. If `failed` is greater than 0, send me the path.

### TF7 Role `base`, apply

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action base-apply
```

Expected: `failed=0`. From here on, Alloy and node_exporter speak TLS, so their pushes and scrapes
fail until TF13. Alerts about that are expected.

### TF8 Check the host scripts against the revision (read-only)

```powershell
& '.\rollout\Compare-HostScripts.ps1' -Target testing
```

Expected: `basetool-test: <n> files of main-<sha> compared, 0 differ`. `>` lines, that is files
only on the host (such as `__pycache__`), are harmless. A `<` line blocks: stop.

### TF9 Promote (`promote-testing`)

Takes the version from `state\testing.json`, so you type nothing:

```powershell
gh workflow run promote-testing.yml --repo krt-profit/basetool -f "version=$((Get-Content -Raw '.\rollout\state\testing.json' | ConvertFrom-Json).version)"
```

### TF10 Wait for the promotion

About 10 seconds after TF9:

```powershell
gh run watch --repo krt-profit/basetool --exit-status (gh run list --repo krt-profit/basetool --workflow promote-testing.yml --limit 1 --json databaseId --jq '.[0].databaseId')
```

Expected: all jobs with `✓`. The paused timer keeps the host on the old release until TF13.

### TF11 Role `edge`, dry run

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action edge-check
```

Expected:
- the redirect (nft table `inet basetool_edge`, `basetool-edge-firewall.service`);
- 80 and 443 removed from firewalld;
- haproxy stopped and removed;
- `failed=0`.

### TF12 Role `edge`, apply

**From here on, 80 and 443 are closed from outside until TF13 is done.**

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action edge-apply
```

Expected: `failed=0`.

### TF13 Deploy now

Blocks for a few minutes and shows something only at the end:

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode deploy
```

Expected:
- under `== verdict lines of this run`: `deploy successful` and `monitoring stack reconciled`
  without `WARN`;
- last, `DEPLOY FINISHED: deploy successful`.

At `health check failed`, `rolled back`, `DEPLOY FAILED` or `DEPLOY DID NOT APPLY`: stop. Do
**not** start the timer; bring the output to me. Then we decide between a fix forward and the
rollback.

### TF13 after the fix (fix forward, decided on Dec 7)

**What happened:**
- The first TF13 run on Dec 7 at 12:00 UTC failed.
- `backend-migrate` sent the database no client certificate, and `db-backend` rejected it. That
  was a bug in the code of #3961, fixed in PR #3964.
- The automatic rollback put back the units and images of v1.27.10, but not the TLS files from
  TF4. The old edge does not trust the new CA. That is why frontend and ingest do not run until the
  next deploy.
- The database is unchanged, and the timer stays paused.

**When:** as soon as PR #3964 is merged and `release-images` is green for its merge commit.

TF1–TF7 and TF11–TF12 do **not** run again. The TLS set, the role `base` and the redirect are
already on the host.

#### TF13-1 Build the files from the fix merge (changes only `state\`)

```powershell
& '.\rollout\Prepare-Rollout.ps1' -Target testing
```

Expected:
- `release-images for <sha>: success (…)`;
- last, `state\testing.json: label main-<9 characters>, …`, with the merge commit of PR #3964
  instead of `f507d2945`.

At `PR 3964 is OPEN, not MERGED` or `release-images has no green run … yet`, wait a few minutes
and repeat the block.

#### TF13-2 Controller to the new revision (changes only WSL)

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action refresh
```

Expected: `controller now holds main-<sha> (<sha>)` with the same revision as in TF13-1.

#### TF13-3 Host scripts against the new revision (read-only)

```powershell
& '.\rollout\Compare-HostScripts.ps1' -Target testing
```

Expected: `basetool-test: <n> files of main-<sha> compared, 0 differ`. A `<` line means that host
scripts have changed as well since `f507d2945`: stop, bring the output to me.

#### TF13-4 Promote

```powershell
gh workflow run promote-testing.yml --repo krt-profit/basetool -f "version=$((Get-Content -Raw '.\rollout\state\testing.json' | ConvertFrom-Json).version)"
```

#### TF13-5 Wait for the promotion

About 10 seconds after TF13-4:

```powershell
gh run watch --repo krt-profit/basetool --exit-status (gh run list --repo krt-profit/basetool --workflow promote-testing.yml --limit 1 --json databaseId --jq '.[0].databaseId')
```

Expected: all jobs with `✓`.

#### TF13-6 Deploy now

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode deploy
```

Expected: `deploy successful`, `monitoring stack reconciled` without `WARN`, last `DEPLOY FINISHED:
deploy successful`. Then continue with TF13a.

At `the testing set is not one release yet` and `DEPLOY DID NOT APPLY`: continue with TF13-7. That
is how it went on Dec 7 at 13:12 UTC:
- For `0cf8fe1bc`, `release-images` rebuilt only the backend.
- It retagged frontend, ingest, `config` and `keycloak-spi` from `f507d2945`.
- The deployer requires five images from one commit (REQ-OPS-036) and rolls out nothing.

#### TF13-7 Build all images from one commit

A manual run of `release-images` always rebuilds all images. The block starts it only if `main` is
still at the revision from `state\testing.json`:

```powershell
if ((gh api repos/krt-profit/basetool/commits/main --jq .sha) -eq (Get-Content -Raw '.\rollout\state\testing.json' | ConvertFrom-Json).rev) { gh workflow run release-images.yml --repo krt-profit/basetool --ref main } else { 'STOP: main has moved past state\testing.json; send me this output' }
```

Expected: no output or a link to the run. At `STOP`: stop, bring the output to me.

#### TF13-8 Wait for the build

About 10 seconds after TF13-7. The run builds both architectures and takes about half an hour:

```powershell
$id = gh run list --repo krt-profit/basetool --workflow release-images.yml --event workflow_dispatch --commit (Get-Content -Raw '.\rollout\state\testing.json' | ConvertFrom-Json).rev --limit 1 --json databaseId --jq '.[0].databaseId'; if ($id) { gh run watch --repo krt-profit/basetool --exit-status $id } else { 'NOT YET: no manual release-images run for this revision; wait 10 seconds and repeat this block' }
```

Expected: all jobs with `✓`. At `NOT YET`, the run is not listed yet: wait briefly, repeat the
block. After that, **TF13-4, TF13-5 and TF13-6 once more**: only the renewed promotion brings the
rebuilt images to `testing`.

### TF13a Old monitoring certificates, plan (read-only)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script retire-old-certs.sh -Mode plan
```

Expected:
- `delete   grafana.crt`, `delete   grafana.key`, `delete   basetool-ca.crt` and one `delete`
  line for each copy `basetool-ca.crt.…`, each with owner and mode;
- on testing these are nine files: in addition two `.backup-…` from October and four `.bak…` and
  `.bringup-…` from Sep 17;
- under `who still reads`: `nothing reads it`;
- `PLAN OK: apply deletes N file(s) without a copy`.

A line `stays    …` is a file that does not belong to v1.27.10. It stays where it is; send it to
me. At `REFUSE`, **stop**: then something still reads the folder, or Grafana does not run on the
new release.

### TF13b Delete the old monitoring certificates

**Irreversible, without an archive** (your decision). A rollback recreates them by the recipe of
v1.27.10: the CA copy from the restored `ca.crt`, the Grafana pair freshly minted (R3).

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script retire-old-certs.sh -Mode apply
```

Expected: per file `deleted /etc/basetool/monitoring/certs/…`, then
`deleted /etc/basetool/monitoring/certs` and `APPLY OK: N file(s) deleted`. If it says
`kept /etc/basetool/monitoring/certs`, a foreign file was in it. That is not an error, but send it
to me.

### TF13c No CA key left on the host (read-only)

```powershell
& '.\rollout\Test-Conformance.ps1' -Target testing -Only internal-ca-key-absent
```

Expected: `PASS  internal-ca-key-absent`. A failure: **stop**, do not start the timer.

### TF14 Deploy timer back on

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode resume
```

Expected: `basetool-deploy.timer: active/enabled` and a line with the next run.

### TF15 Prometheus web configuration, plan (step 10)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script prometheus-web-tls.sh -Mode plan
```

Expected: `prometheus-web.yml: differs` and `PLAN OK`. At `NOTHING TO DO`, TF16 is skipped. Up to
this point, Grafana and Tempo do not reach Prometheus. Empty dashboards are expected.

### TF16 Prometheus web configuration, apply

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script prometheus-web-tls.sh -Mode apply
```

Expected:
- `promtool: SUCCESS`;
- `prometheus.service restarted`;
- `up{job="prometheus"} = 1`;
- `prometheus-web.yml: same` and `APPLY OK`.

If `promtool` rejects it, the file stays unchanged. Then stop.

---

## 3. Testing acceptance (read-only)

### TA1 Deploy and containers

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-check.sh
```

Expected:
- in the last apply run, `deploy successful`;
- all 14 containers `running healthy` (or `running -`), `backend`, `frontend` and `ingest` with the
  revision of the merge commit;
- under `== edge`: `network mode host`;
- listeners on 8080 (TCP) and 8443 (TCP and UDP), and 8081 only on `127.0.0.1` and `[::1]`; none
  on 80 or 443, because the redirect handles that;
- haproxy `inactive` and not installed, `basetool-edge-firewall.service active`, timer `active`;
- under `edge log, TLS or upstream errors`: `edge log lines read: <n>` with n greater than 0, then
  `none`; last `exit 0`.

### TA2 Conformance, complete

Asks locally for sudo:

```powershell
& '.\rollout\Test-Conformance.ps1' -Target testing
```

Expected: no failure, in particular `client-address-visible`, `edge-host-network`,
`edge-firewall`, `internal-ca-key-absent`, `internal-tls-file-modes` and `prometheus-web-tls`.

**Testing sits behind a reverse proxy that terminates TLS, so checks from outside measure that
proxy, not the edge.** The proxy speaks HTTP/1.1 to the edge and sends no PROXY protocol. On
testing, these checks are therefore not a failure of the edge:
- `client-address-visible`: the edge always sees the reverse proxy.
- `vhost-reachable` for Grafana: the reverse proxy does not serve the testing host's Grafana name
  and drops the connection.
- `ipv6-reachable`: the testing host names have no AAAA record.

Real on testing and to be noted:
- `redis-requires-auth` and `redis-default-user-off` fail until TA4a, because the check of
  `0cf8fe1bc` still asks Redis without TLS (a bug of the check in #3961, fixed in PR #3965). TA2a
  ran the merged version against testing: both PASS (Dec 7). From TA4a-1 on, `Prepare-Rollout.ps1`
  builds the check from `2f0ba1087`, which contains the fix; then both pass in TA2 as well.
- `env-reaches-the-units` names two lines in `basetool.env` that no unit reads
  (`BASETOOL_VERSION`, `BASETOOL_KEYSTORE_HOST_PATH`). They do not come from this rollout.
- `host-exporter-versions` was due to my wrapper (the compose file was missing next to the check).
  Fixed; before the next run, TF13-1 or P3 rebuilds the tools.

### TA2a Redis checks from PR #3965 (read-only, asks locally for sudo)

Runs with the version of the check from PR #3965 (`state\tools-pr3965`), not with the one of
testing. It is byte-identical to the merged one in `cd5d35c48`:

```powershell
& '.\rollout\Test-Conformance.ps1' -Target testing -Tools tools-pr3965 -Only redis-requires-auth, redis-default-user-off
```

Expected: `PASS  redis-requires-auth` (`refused with -NOAUTH by redis-session and redis-shared`)
and `PASS  redis-default-user-off` (`default off`). That proves the fix on the real host before PA2
needs it on production.

### TA3 From outside: protocols, TLS versions, ports

```powershell
& '.\rollout\Test-EdgeOutside.ps1' -Target testing
```

Expected for every name:
- `PASS … --http1.1: HTTP/1.1 …`, `--http2`, `--http3-only: HTTP/3 …`;
- `TLS 1.2 only` and `TLS 1.3 only`;
- `Alt-Svc: h3=":443"…`, `port 80: 301 https://…` (or 308);
- `TLS 1.1 offered and refused by the server`;
- `tcp/8080`, `tcp/8443` and `tcp/8081 closed from outside`.

At the end, `EDGE OUTSIDE OK`.

**On testing, TA3 measures the reverse proxy** (see TA2): it has HTTP/3 off, sets its own HSTS,
sends no `Alt-Svc` and does not know Grafana. The answers for `tcp/8080` and `tcp/8443` do not come
from the testing host either. On testing, TA3a checks the edge directly on the host. For
production, TA3 applies unchanged (PA3).

### TA3a Edge directly on the host (read-only, without sudo)

```powershell
ssh basetool-test 'for n in TESTING_HOST ingest.TESTING_HOST grafana.TESTING_HOST; do printf "%s " $n; curl -sk -D - -o /dev/null --max-time 10 --resolve $n:443:127.0.0.1 -w "HTTP/%{http_version} %{http_code}\n" https://$n/ | tr -d "\r" | grep -iE "^(alt-svc|strict-transport-security):|^HTTP/[0-9.]+ [0-9]+$" | tr "\n" " "; echo; done'
```

Expected per name: `alt-svc: h3=":443"; ma=86400`, `strict-transport-security: max-age=63072000;
includeSubDomains; preload` and `HTTP/2 200` (frontend), `HTTP/2 401` (ingest), `HTTP/2 302`
(Grafana, redirect to the login). That is the edge itself: TLS, HTTP/2, the forwarding through the
host's redirect of 443, and mTLS to every upstream.

### TA3b node_exporter speaks TLS (read-only)

```powershell
ssh basetool-test 'curl -s -o /dev/null -w %{http_code} http://127.0.0.1:9100/metrics; echo'
```

Expected: `400` (the exporter requires TLS). At `200`, it still runs without TLS: then TA3c;
otherwise TA3c is skipped.

### TA3c Restart node_exporter (only at `200` in TA3b)

The first TF7 run aborted after it had written the TLS configuration. That lost its restart, and
the second run already saw the file as `ok`. A reboot of the host takes care of it as well.

```powershell
ssh -t basetool-test 'sudo systemctl restart prometheus-node-exporter.service && sleep 3 && curl -s -o /dev/null -w %{http_code} http://127.0.0.1:9100/metrics; echo'
```

Expected: `400`.

### TA4 Monitoring

Asks for sudo:

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script monitoring-check.sh
```

Expected: `PASS every target is up`, `PASS the collector wrote <n>s ago`, `PASS none of the five
edge alerts fires for this host`, `MONITORING OK`.

The check is given the time from `state\testing-facts.env` (the survey before the window, on
testing Dec 7 10:39 UTC). Every other firing alert (except `Watchdog`) is then
- `INFO <alert>: fired in the 7 days before the survey`, if it was already firing before the
  rollout, or
- `FAIL <alert>: new since the survey`: then stop and send me the output.

Right after a deploy or a reboot, targets or alerts from the window can still be left over. Then
wait 10 minutes and repeat.

Before TA4a, these lines are expected on testing: `FAIL the collector has never written`, plus
`FAIL EdgeFirewallMetricsStale: new …` and `FAIL SystemdUnitFailed: new …`. That is the bug that
TA4a fixes.

On testing:
- **`INFO EdgeClientProtocolRefused on https://…profit-base.online…`** is expected. Prometheus
  probes the production names from every host, and production sends no `Alt-Svc` before PF13. The
  alert counts only for the host's own names (`EDGE_HOST_*`).
- These alerts do not come from this rollout and should appear as `INFO … fired in the 7 days
  before the survey`:
  - `AlertmanagerNotificationsFailing`: placeholder receiver, `example.invalid`, no SMTP;
  - `AlertmanagerConfigNotRendered`: the template did not change with #3961;
  - `CatalogueAttemptIncomplete`: the SC wiki sync has reported `SHIP_TYPE=PARTIAL` daily since at
    least Dec 3;
  - `BankBookingApprovalOverdue` and `JobOrderInvalidResponsibility`: the state of the test data
    (a booking waiting for over 48 h, orders with an invalid responsibility), independent of the
    transport;
  - `HostRebootRequired`.

### TA4a Collector fix on testing (PR #3967)

**Why:** `basetool-edge-firewall-metrics.service` never ran on testing. The unit ran as root but
was allowed to keep only `CAP_NET_ADMIN`, and the textfile directory belongs to `deploy`. Every run
ended with `Permission denied`. That left `EdgeFirewallNotLoaded`, `EdgeEgressRefused` and
`EdgeRedirectTargetForeign` blind. PR #3967 (`2f0ba1087`) runs the collector as `deploy`, with
`CAP_NET_ADMIN` as its only capability (your decision of Dec 7).

**What changes:**
- The role `base` installs the new unit.
- After that we promote and deploy `2f0ba1087`. That way testing runs the state that also contains
  #3965 and #3966. The image-reuse session already installed `deploy.sh` and
  `lib/deploy-release.sh` from #3966; they have not changed since.
- A separate promotion of `sha-91191dc` is no longer needed.

**When:** as soon as `release-images` is green for `2f0ba1087`.

#### TA4a-1 Build the files from the fix merge (changes only `state\`)

```powershell
& '.\rollout\Prepare-Rollout.ps1' -Target testing
```

Expected: `release-images for 2f0ba1087: success (…)` and last `state\testing.json: label
main-2f0ba1087, …`. At `release-images has no green run … yet`, wait a few minutes and repeat the
block.

#### TA4a-2 Controller to the new revision (changes only WSL)

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action refresh
```

Expected: `controller now holds main-2f0ba1087 (2f0ba1087…)`.

#### TA4a-3 Host scripts against the new revision (read-only)

```powershell
& '.\rollout\Compare-HostScripts.ps1' -Target testing
```

Expected: `basetool-test: <n> files of main-2f0ba1087 compared, 0 differ`. A `<` line: stop, bring
the output to me.

#### TA4a-4 Role `base`, dry run

Asks for the become password:

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action base-check
```

Expected:
- `failed=0`;
- in the diff of `basetool-edge-firewall-metrics.service`, the lines `-User=root`, `+User=deploy`
  and `+AmbientCapabilities=CAP_NET_ADMIN`.

If the dry run shows further changed tasks, send me the log path from the first line.

#### TA4a-5 Role `base`, apply

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action base-apply
```

Expected: `failed=0`.

#### TA4a-6 Check the collector (read-only, takes a little over a minute)

```powershell
ssh basetool-test 'systemctl show -p User -p AmbientCapabilities basetool-edge-firewall-metrics.service; sleep 70; systemctl is-failed basetool-edge-firewall-metrics.service; stat -c "%U %y" /var/lib/basetool/textfile/edge-firewall.prom'
```

Expected:
- `User=deploy` and `AmbientCapabilities=cap_net_admin`;
- `inactive`, not `failed`;
- `deploy 2026-12-07 …` with a time from the last minute.

If it still says `User=root` or `failed`, the role's reload got lost (as in TF7): continue with
TA4a-6b. Otherwise TA4a-6b is skipped.

#### TA4a-6b Reload systemd (only if TA4a-6 shows `User=root` or `failed`)

```powershell
ssh -t basetool-test 'sudo systemctl daemon-reload && sudo systemctl start basetool-edge-firewall-metrics.service; systemctl is-failed basetool-edge-firewall-metrics.service; stat -c "%U %y" /var/lib/basetool/textfile/edge-firewall.prom'
```

Expected: `inactive` and `deploy 2026-12-07 …` with the time of just now.

#### TA4a-7 Promote

```powershell
gh workflow run promote-testing.yml --repo krt-profit/basetool -f "version=$((Get-Content -Raw '.\rollout\state\testing.json' | ConvertFrom-Json).version)"
```

#### TA4a-8 Wait for the promotion

About 10 seconds after TA4a-7:

```powershell
gh run watch --repo krt-profit/basetool --exit-status (gh run list --repo krt-profit/basetool --workflow promote-testing.yml --limit 1 --json databaseId --jq '.[0].databaseId')
```

Expected: all jobs with `✓`.

#### TA4a-9 Deploy now

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode deploy
```

Expected: `DEPLOY FINISHED: deploy successful`, or `DEPLOY FINISHED: nothing to apply` if
`2f0ba1087` changed no image. `DEPLOY DID NOT APPLY`: stop, bring the output to me.

**After that, TA1, TA2 and TA4 once more, then TA5.** TA2a and TA3a–TA3c do not run again.

### TA5 Browser

- The testing host's frontend name: sign in as a member and open a page with data, then as an
  admin.
- Grafana is skipped on testing (your decision of Dec 7): the reverse proxy does not forward the
  testing host's Grafana name. For testing, TA3a is enough (`HTTP/2 302` to the login through the
  edge). PA6 checks the sign-in through Keycloak and the data sources on production.

**Only when TA1–TA5 pass does it go on with production.**

---

## 4. Prepare production

### P0 Prerequisites (met)

- Testing is accepted (Dec 7, TA1–TA5 on `2f0ba1087`).
- Release `v1.28.0` is published (tag on `f7f4732ef`, 15:54 UTC). It contains #3961 and the fixes
  #3964, #3965 and #3967. After `2f0ba1087`, only the two release commits reached `main`.
- The promote run 47862978813 is waiting for the approval. You give it only in PF9.

### P0a Release against the accepted state (read-only)

```powershell
git -C '.\basetool' fetch --tags --quiet origin; git -C '.\basetool' diff --name-only 2f0ba1087 v1.28.0 -- . ':!CHANGELOG.md' ':!changelog.d' ':!*/docs/*-bom.json' ':!*/docs/*-bom.xml'
```

Expected: no output. Then the release differs from `2f0ba1087` only in the changelog and the
SBOMs. Any other file means: stop, bring the output to me. (I checked it on Dec 7 at 16:13: no
output.)

### P1 `release-images` green for the release

```powershell
gh run list --repo krt-profit/basetool --workflow release-images.yml --branch v1.28.0 --limit 1
```

Expected: `completed  success` (run 47859737009).

### P2 443/udp in the Hetzner Cloud Firewall

In the Hetzner Console: *Firewalls → the server's firewall → Inbound → Add rule*, protocol
**UDP**, port **443**, sources *Any IPv4* and *Any IPv6*. Before the window nothing answers there.

### P3 Build the files from the release

```powershell
& '.\rollout\Prepare-Rollout.ps1' -Target production -Ref v1.28.0
```

Expected: `state\production.json: label v1.28.0, revision f7f4732ef, image version 1.28.0`. At
`does not contain the merge commit of PR 3961` or `does not contain the fix of PR 3964` (or
`3965`, `3967`), it is the wrong release: stop.

### P4 Point the controller at the release

The controller is the same for both hosts. It now switches from the testing state to the release.

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action refresh
```

Expected: `controller now holds v1.28.0 (…)`.

### P5 Survey of production (read-only, asks for sudo)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script host-prep-read.sh
```

Expected: `SURVEY OK`. Note the fingerprint under `-- current CA` (**old prod CA**). Stop at any
`PROBLEM` line, as in T3.

### P6 Fetch the facts file

```powershell
scp basetool-prod:adr0439-facts.env '.\rollout\state\production-facts.env'
```

### P7 Delete the facts file on the host

```powershell
ssh basetool-prod 'rm -f adr0439-facts.env'
```

### P8 Create the TLS set for production

With the **production store password** (`SERVER_SSL_KEY_STORE_PASSWORD` from the password manager,
twice). The CA is a different one from the testing CA.

```powershell
& '.\rollout\Mint-HostTls.ps1' -Target production
```

Expected as in T6:
- `RESULT ok: 46 files verified, no CA key among them`;
- note the **new prod CA**; it must differ from the **new testing CA**;
- note the **prod bundle**.

### P9 Bundle to the host

```powershell
scp '.\rollout\state\production-adr0439-tls.tar' basetool-prod:adr0439-tls.tar
```

### P10 Make the bundle readable only by you, and check

```powershell
ssh basetool-prod 'chmod 0600 adr0439-tls.tar && stat -c "%a %U %n" adr0439-tls.tar .'
```

Expected: `600 … adr0439-tls.tar` and `700 … .`.

### P11 Install plan (read-only)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script install-internal-tls.sh -Mode plan
```

Expected as in T9: bundle sha256 equal to the **prod bundle**, `new CA` equal to the **new prod
CA**, `current CA` equal to the **old prod CA**, `PLAN OK`.

### P12 Delete the local bundle

```powershell
Remove-Item '.\rollout\state\production-adr0439-tls.tar'
```

### P13 Baseline: no CA key on the host

```powershell
& '.\rollout\Test-Conformance.ps1' -Target production -Only internal-ca-key-absent, internal-tls-file-modes
```

Expected as in T11: `internal-tls-file-modes` passed. `internal-ca-key-absent` may fail only with
the old Grafana pair and with real CA keys, which P13a–P13c clear away.

### P13a Search for old CA keys (read-only)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script remove-ca-key.sh -Mode plan
```

Expected as in T11a. If it is `PLAN OK: apply shreds 0 file(s)`, P13b and P13c are skipped; P13
has then already shown that only the Grafana pair is left.

### P13b Destroy old CA keys

**Irreversible**, as in T11b. Copies in older Hetzner snapshots and backups remain and are
worthless after the window.

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script remove-ca-key.sh -Mode apply
```

Expected as in T11b, with the same number as in P13a.

### P13c Only the Grafana pair left (read-only)

```powershell
& '.\rollout\Test-Conformance.ps1' -Target production -Only internal-ca-key-absent
```

Expected as in T11c: exactly the one finding `…/monitoring/certs/grafana.key`. If production has
no self-signed Grafana pair, it is `PASS`. Any other path: **stop**.

### P13d Search for leftovers of the migration (read-only)

On testing, `/root/basetool-migration` held a leftover of the migration of Oct 31 with old copies
of `basetool.env` and `backup.env`. It was destroyed before the window (your decision of Dec 7).
For production:

```powershell
ssh -t basetool-prod 'sudo find /root/basetool-migration -type f \( -name "*.p12" -o -name "*.pfx" -o -name "*.jks" -o -name "*.env" -o -name "dotenv" -o -name "*.tar" \) -printf "%u %8s %TY-%Tm-%Td %p\n"'
```

Expected: `No such file or directory`. Then P13e and P13f are skipped. If the folder exists, send
me the output. A `.p12`, `.pfx` or `.jks` can contain a key that `remove-ca-key.sh` does not see,
and we look at that before deleting.

### P13e Check that nothing references the folder (read-only)

```powershell
ssh -t basetool-prod 'sudo grep -rlsF /root/basetool-migration /etc/systemd /etc/containers /etc/basetool /etc/cron.d /etc/crontab /var/spool/cron /opt/basetool ~basetool/.config ~deploy/.config; echo check done'
```

Expected: only `check done`. If a path appears before it: do **not** delete; bring the output to
me.

### P13f Destroy the leftovers of the migration

**Irreversible.** Overwrites every file with `shred -u` and deletes the folder:

```powershell
ssh -t basetool-prod 'sudo find /root/basetool-migration -type f -exec shred -u {} + && sudo rm -rf /root/basetool-migration && sudo test ! -e /root/basetool-migration && echo basetool-migration removed'
```

Expected: `basetool-migration removed`.

### P14 Prepare the rollback

Takes the running revision from the facts file, plus the release tag that points to it:

```powershell
& '.\rollout\Prepare-Rollout.ps1' -Target production -Rollback
```

Expected: `rollback target from the survey: v1.27.…` and
`state\production-rollback.json: label v1.27.…, …, image version 1.27.…`.

### P15 Vulnerability gate (skipped, already passed)

The waiting run 47862978813 passed the gate at 16:10 UTC: all six `Scan` jobs `✓`. **Do not start
another run.** `promote.yml` runs in the group `promote-stable` only once at a time. A new run
would queue behind the waiting one and check nothing before the window.

---

## 5. Production window

### PF1 Snapshot (recommended)

In the Hetzner Console: *Server → Snapshots → Create snapshot*. PF2 backs up the database.

### PF2 Fresh backup

```powershell
ssh -t basetool-prod 'sudo systemctl start basetool-backup.service && sudo tail -n 2 /var/log/basetool/backup.log'
```

Expected: `backup complete` with the current time. Note it: this is your restore point.

### PF3 Pause the deploy timer

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-timer.sh -Mode pause
```

Expected: `PAUSED: …`.

### PF4 Install the TLS set

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script install-internal-tls.sh -Mode apply
```

Expected: `APPLY OK: 46 files installed from the CA sha256 <new prod CA>`, plus the `backup:`
line.

### PF5 Correct modes

```powershell
& '.\rollout\Test-Conformance.ps1' -Target production -Only internal-tls-file-modes
```

Expected: `PASS  internal-tls-file-modes`.

### PF6 Role `base`, dry run

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action base-check
```

Expected: `failed=0`.

### PF7 Role `base`, apply

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action base-apply
```

Expected: `failed=0`. If the run aborts (connection lost, Ctrl+C), the restarts it had queued up
to then are lost. A second run does not catch up on them. PF7a reveals that for node_exporter.

### PF7a node_exporter speaks TLS (read-only)

```powershell
ssh basetool-prod 'curl -s -o /dev/null -w %{http_code} http://127.0.0.1:9100/metrics; echo'
```

Expected: `400`. At `200`, restart it before PF8:

```powershell
ssh -t basetool-prod 'sudo systemctl restart prometheus-node-exporter.service && sleep 3 && curl -s -o /dev/null -w %{http_code} http://127.0.0.1:9100/metrics; echo'
```

Expected afterwards: `400`.

### PF8 Check the host scripts against the release

```powershell
& '.\rollout\Compare-HostScripts.ps1' -Target production
```

Expected: `0 differ`. `host_scripts_installed=true` in PF9 depends on it.

### PF9 Promote: approve the waiting run

Run 47862978813 (`version=1.28.0`, `host_scripts_installed=true`) has been waiting since 16:09
UTC. First check that it is still waiting (read-only):

```powershell
gh run view 47862978813 --repo krt-profit/basetool --json status,jobs --jq '.status, (.jobs[] | select(.name == "Approve production promotion") | .status)'
```

Expected: `waiting` twice. Then approve in GitHub:
[run 47862978813](https://github.com/krt-profit/basetool/actions/runs/47862978813) → *Review
deployments* → `production` → *Approve and deploy*.

If it shows anything else (the run was cancelled or has expired), start a new run and approve it
the same way:

```powershell
gh workflow run promote.yml --repo krt-profit/basetool -f "version=$((Get-Content -Raw '.\rollout\state\production.json' | ConvertFrom-Json).version)" -f host_scripts_installed=true
```

### PF10 Wait for the promotion

```powershell
gh run watch 47862978813 --repo krt-profit/basetool --exit-status
```

If you started a new run in PF9, watch that one instead:

```powershell
gh run watch --repo krt-profit/basetool --exit-status (gh run list --repo krt-profit/basetool --workflow promote.yml --limit 1 --json databaseId --jq '.[0].databaseId')
```

Expected: all jobs `✓`. The last job, *Keep testing at or ahead of stable*, also sets `:testing`
to 1.28.0, because testing ran on `2f0ba1087`, an ancestor of the release. Testing's timer deploys
that within five minutes; the code is the accepted one (PA7 checks).

If the promotion fails, the host keeps running the old release. But it already has the new TLS set
and the new host scripts. Do **not** start the timer; bring the output to me. Then we decide
between a fix forward and the rollback.

### PF11 Role `edge`, dry run

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action edge-check
```

Expected: redirect, 80 and 443 out of firewalld, haproxy removed, `failed=0`.

### PF12 Role `edge`, apply

**From here on, profit-base.online is closed from outside until PF13 is done.**

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action edge-apply
```

Expected: `failed=0`.

### PF13 Deploy now

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-timer.sh -Mode deploy
```

Expected: `deploy successful`, `monitoring stack reconciled` without `WARN`, last `DEPLOY FINISHED:
deploy successful`. Otherwise as in TF13: stop, leave the timer off.

### PF13a Old monitoring certificates, plan (read-only)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script retire-old-certs.sh -Mode plan
```

Expected as in TF13a. At `REFUSE`, **stop**.

### PF13b Delete the old monitoring certificates

**Irreversible, without an archive**, as in TF13b.

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script retire-old-certs.sh -Mode apply
```

Expected as in TF13b.

### PF13c No CA key left on the host (read-only)

```powershell
& '.\rollout\Test-Conformance.ps1' -Target production -Only internal-ca-key-absent
```

Expected: `PASS  internal-ca-key-absent`. A failure: **stop**, do not start the timer.

### PF14 Deploy timer back on

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-timer.sh -Mode resume
```

### PF15 Prometheus web configuration, plan

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script prometheus-web-tls.sh -Mode plan
```

Expected: `differs` and `PLAN OK`.

### PF16 Prometheus web configuration, apply

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script prometheus-web-tls.sh -Mode apply
```

Expected: `promtool: SUCCESS`, `up{job="prometheus"} = 1`, `APPLY OK`.

---

## 6. Production acceptance (read-only)

### PA1 Deploy and containers

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-check.sh
```

Expected as in TA1, on `v1.28.0`. `release-images` reused an existing build for `backend`,
`frontend` and `ingest`; if they show a revision other than `f7f4732ef`, I reconcile it with you.

### PA2 Conformance, complete

```powershell
& '.\rollout\Test-Conformance.ps1' -Target production
```

Expected: no failure.

### PA3 From outside

```powershell
& '.\rollout\Test-EdgeOutside.ps1' -Target production
```

Expected: `EDGE OUTSIDE OK` for profit-base.online, ingest and grafana.

### PA4 `edge-deny-probe` from GitHub

```powershell
gh workflow run edge-deny-probe.yml --repo krt-profit/basetool
```

About 10 seconds later:

```powershell
gh run watch --repo krt-profit/basetool --exit-status (gh run list --repo krt-profit/basetool --workflow edge-deny-probe.yml --limit 1 --json databaseId --jq '.[0].databaseId')
```

Expected: `✓`.

### PA5 Monitoring

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script monitoring-check.sh
```

Expected: `PASS every target is up`, `PASS the collector wrote <n>s ago`, `PASS none of the five
edge alerts fires for this host`, `MONITORING OK`. Every other alert appears as `INFO … fired in
the 7 days before the survey` (time from `state\production-facts.env`); a `FAIL … new since the
survey` means: stop, bring the output to me. Right after the window, repeat after 10 minutes if
needed.

### PA6 Browser

- `https://profit-base.online`: sign in as a member and as an admin (password and OTP), open a
  page with data.
- Sign in to Grafana through Keycloak, a dashboard with data.

### PA7 Testing on 1.28.0 (read-only)

After PF10, `promote.yml` set `:testing` to 1.28.0 (see PF10).

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-check.sh
```

Expected as in TA1: an apply run after the promotion with `deploy successful`, and all containers
running.

---

## 7. Rollback (only if needed)

**When:**
- If something fails **before** TF4/PF4 reports `APPLY OK`, nothing has changed: only turn the
  timer back on (TF14/PF14).
- After that, if a step fails or the acceptance does not pass and there is no quick fix forward:
  the steps below.
- The database is not affected by ADR-0439. A restore is not needed for it.
- The rollback does not undo T11b/P13b. A destroyed CA key stays destroyed, and v1.27.10 does not
  need it.

Each step has a block for testing and below it one for production. Use only those of the affected
host.

### R1 Pause the timer (if it is running)

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode pause
```

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-timer.sh -Mode pause
```

### R2 Host rollback, plan

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script rollback-host.sh -Mode plan
```

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script rollback-host.sh -Mode plan
```

Expected:
- the backup from TF4/PF4 with its sha256;
- `restore` lines for `secrets/tls`, `basetool.env` and `prometheus-web.yml`;
- `remove` lines for the new files, such as `edge.key`;
- after TF13b/PF13b, in addition `recreate …/basetool-ca.crt from the restored ca.crt` and
  `mint     …/grafana.{crt,key}`; before it, these two lines are missing;
- `disable` for the edge firewall;
- `PLAN OK`.

### R3 Host rollback, apply

Restores the old files with their ACLs, recreates the certificates of v1.27.10 under
`/etc/basetool/monitoring/certs` (if TF13b/PF13b deleted them), switches off the edge firewall and
deletes the nft table:

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script rollback-host.sh -Mode apply
```

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script rollback-host.sh -Mode apply
```

Expected: `current CA: <old CA>` and `APPLY OK: files restored, edge redirect removed`. After
TF13b/PF13b, it is preceded by `recreated …/basetool-ca.crt` and
`minted …/grafana.{crt,key} for container uid …`. The new Grafana pair is again self-signed with
`CA:TRUE`, as v1.27.10 expects.

### R4 Controller to the old release

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action refresh -Rollback
```

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action refresh -Rollback
```

### R5 Whole role of the old release, dry run

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action full-check -Rollback
```

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action full-check -Rollback
```

Expected: haproxy is installed, 80 and 443 opened in firewalld, fail2ban back on firewalld,
`failed=0`.

### R6 Whole role of the old release, apply

```powershell
& '.\rollout\Invoke-Role.ps1' -Target testing -Action full-apply -Rollback
```

```powershell
& '.\rollout\Invoke-Role.ps1' -Target production -Action full-apply -Rollback
```

Expected: `failed=0`.

### R7 Promote the old release

Only needed if TF9/PF9 has already run. Testing:

```powershell
gh workflow run promote-testing.yml --repo krt-profit/basetool -f "version=$((Get-Content -Raw '.\rollout\state\testing-rollback.json' | ConvertFrom-Json).version)"
```

Production, followed by the approval in GitHub as in PF9:

```powershell
gh workflow run promote.yml --repo krt-profit/basetool -f "version=$((Get-Content -Raw '.\rollout\state\production-rollback.json' | ConvertFrom-Json).version)" -f host_scripts_installed=true
```

Wait as in TF10/PF10.

### R8 Deploy now

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode deploy
```

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-timer.sh -Mode deploy
```

Expected: `DEPLOY FINISHED: deploy successful`, or `DEPLOY FINISHED: nothing to apply` if nothing
was ever promoted. `DEPLOY DID NOT APPLY` means: stop, bring the output to me.

### R9 Timer back on

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script deploy-timer.sh -Mode resume
```

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script deploy-timer.sh -Mode resume
```

After that, `deploy-check.sh` (TA1/PA1) and the browser. `monitoring-check.sh` assumes the files of
the new release. After a rollback you therefore check the monitoring in Grafana. The backup under
`/root` stays until we have discussed the next attempt.

---

## 8. Afterwards

### D1 Clean up on the hosts

Only when you no longer want a rollback. Deletes `/root/adr0439-backup-*.tar` (it holds the old
keys and the old `basetool.env`) as well as leftovers of the bundle and the facts file.

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-test -Script cleanup-host.sh
```

```powershell
& '.\rollout\Invoke-HostScript.ps1' -SshHost basetool-prod -Script cleanup-host.sh
```

Expected: one `remove` line per path and `CLEANUP OK`.

### D2 Delete the snapshots

Delete the testing snapshot `pre-adr0439` and the Hetzner snapshot as soon as both hosts are
accepted. They contain the old leaf keys and the old Grafana pair, but no `ca.key` any more,
because T11b/P13b runs before them. Older backups and snapshots of the hosts from before T11b/P13b
still contain the old `ca.key`. After the window nobody trusts it any more.

### D3 Local files

After that, `state\` holds no keys any more, only controller tars, role names and host names. Tell
me, and I delete the whole `.\rollout\` folder and tick off #3962.

### D4 Remember

- The new leaves are valid for one year from the mint. The rotation is in `docs/deployment.md` →
  *Internal keystore and certificate rotation*.
