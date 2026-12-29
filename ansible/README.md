# Host provisioning

The Basetool host bootstrap, as an Ansible role. [ADR-0188](../docs/adr/0188-the-host-bootstrap-is-an-ansible-role.md).
It built the testing host and the production host (Rocky Linux 10, rootless
Podman), which has served since the cutover on 2026-09-22. How the stack is then
delivered and operated is [`docs/deployment.md`](../docs/deployment.md).

> [!important] This tree provisions. It does not deploy.
> Images, unit files and configuration bundles reach the host by `REQ-OPS-001`'s **pull-only** path,
> driven by `deploy.sh` on a timer. This role installs packages, creates the accounts and the
> subuid range, lays out and owns the directories, sets SELinux contexts, configures Podman, the
> firewall, fail2ban, the kernel redirect of 80/443 to the edge with the edge's egress limit and
> the host half of the monitoring plane, and installs
> the operational scripts and their timers. **It must never grow into a second delivery path**: it
> ships no image, no Quadlet unit of the stack and no configuration bundle, and it is never
> scheduled on the host. That boundary is the load-bearing half of ADR-0188.
>
> **When it runs** (ADR-0188): in full, against a host that is not serving yet; and afterwards only
> for a **deliberate host change** — a new operational script, a changed alias or firewall rule —
> usually limited with `--tags`. On production every such run is a host write: owner-approved,
> `--check --diff` first.

The testing host is built first and production from the same role with the same variables except
where the two genuinely differ ([`PODMAN_MIGRATION_PLAN.md` §11](../docs/archive/PODMAN_MIGRATION_PLAN.md)):
a prose checklist executed twice is two procedures that resemble each other, and this makes "the
same procedure" literal, checkable and re-runnable.

## Where the reasoning lives

[`docs/archive/PODMAN_HOST_BOOTSTRAP.md`](../docs/archive/PODMAN_HOST_BOOTSTRAP.md) carries the
**why** — why redis needs uid 999 and cannot chown its own data directory, why the Keycloak
provider directory must exist, why SELinux bites the certificate handover first, why there are two
firewalls. It is archived as the record of the bootstrap it describes and is not duplicated here.
The task files themselves carry the measurements behind each step. This README carries the **what**.

## What the role does

| Task file | Tag(s) | What |
|---|---|---|
| `00-preflight.yml` | `preflight` | EL 10, cgroup v2, SELinux loaded — and **sets** enforcing, scheduling a relabel and saying a reboot is owed when it had to change the mode |
| `05-epel.yml` | `packages`, `epel` | `epel-release` for its key, and `/etc/yum.repos.d/epel.repo` written by the role: one `[epel]` whose metalink names the host's own minor (`epel-10.3` on Rocky 10.3), never the packaged template's dnf variables; refuses a release that names no minor (REQ-OPS-062) |
| `10-packages.yml` | `packages` | podman, passt, netavark, aardvark-dns, crun, skopeo, restic, acl, rsync, firewalld, SELinux tooling; asserts the Podman floor; removes cockpit and refuses a host still listening on 9090 |
| `15-cosign.yml` | `packages`, `cosign` | the upstream cosign binary, checked against the sha256 pinned in `defaults/main.yml` |
| `20-user.yml` | `user` | the service user `basetool`, its subuid/subgid range, lingering |
| `22-deploy-user.yml` | `user`, `deploy` | the `deploy` account and the sudoers bridge to `basetool` (the podman sub-commands in `basetool_host_deploy_podman_subcommands`, `systemctl --user *`, `systemctl restart alloy.service`) — and proves it works. The list is exactly what the `rt_*` seam and the four deploy-account scripts run; `scripts/check-deploy-podman-allowlist.py` (repo-lint) fails when a script starts using another sub-command or an entry goes unused. `podman unshare` is admitted only as `unshare --rootless-netns /usr/bin/curl`, the backup's mutual-TLS snapshot request to Prometheus. `podman run` and `exec` are on it, so `deploy` can still run any code **as `basetool`**; it cannot become root |
| `23-admin-access.yml` | `access` | the operator's admin account (`basetool_host_admin_user`) with exactly the inventory's keys, `wheel` + `adm` + `systemd-journal`, sudo **with its password** plus a password-free read grant (`basetool_host_admin_read_podman_subcommands` as `basetool`, `sshd -T`, `fail2ban-client status`), the auditd watches on the SSH config and both `~/.ssh`; with `basetool_host_ssh_lock_root: true` also `00-basetool-access.conf` (`PermitRootLogin no`, `AllowUsers`), checked with `sshd -T` before the reload, root's keys emptied and `basetool_host_retired_admin_users` removed (REQ-OPS-052) |
| `30-directories.yml` | `directories` | the roots `/etc/basetool`, `/etc/basetool/redis` (the two Redis ACL files, root-owned and outside every container-writable directory), `/var/lib/basetool`, `/var/log/basetool` and `/var/cache/basetool`, the release tree `/opt/basetool`, `/var/lib/basetool/deploy`, `/etc/basetool/deploy`, the setgid `/etc/basetool/env.d`, the backup staging tree, the unit delivery directory `/etc/containers/systemd/users/<uid>`, every data directory at its **translated** owner |
| `25-scripts.yml` | `scripts` | `deploy.sh`, `backup.sh`, `restore-drill.sh`, `container-cleanup.sh`, `lib/container-runtime.sh`, `lib/common.sh`, the five `lib/deploy-*.sh`, `lib/restic-repo.sh`, `lib/backup-months.sh`, `render-env-d.py`, `env_file.py`, `host_companions.py` with its inventory `host-companions.json`, `render-redis-acl.py` (root-owned, `0755`) and the two Redis ACL rules templates `redis-session-users.acl.tmpl` and `redis-shared-users.acl.tmpl` (`0644`), and removes the files it no longer installs (`redis-users.acl.tmpl`, and `mint-internal-tls.sh`, because the internal CA is minted on the owner's workstation only, ADR-0439); the four `basetool-*` units and timers with their shared sandbox drop-in `10-deploy-account-sandbox.conf` (`basetool_host_deploy_account_units`) and the templated `20-service-user.conf`, which orders each after `user@<basetool uid>.service` so its sandbox sees `basetool`'s runtime, logrotate, the lock tmpfiles; timers **enabled, not started** |
| `40-selinux.yml` | `selinux` | `container_file_t` on the data tree, `bin_t` on the scripts, `restorecon -RF` |
| `27-observability.yml` | `observability`, `monitoring` | node_exporter, alloy (enabled, not started), prometheus-podman-exporter as a user unit of `basetool`, persistent journald bounded to 31 days and 4G (REQ-OBS-010), log-source permissions for alloy, the cgroup, certificate-expiry and edge-firewall collectors and their timers (started) |
| `45-updates.yml` | `updates` | `dnf-automatic` for **security advisories only**, the container runtime excluded, never rebooting; its timer moved to 07:00 (started); an `ExecStopPost=` that records each run and `basetool-host-updates-metrics.service`, which re-reads `needs-restarting -r` at boot (REQ-OPS-032) |
| `50-podman.yml` | `podman` | the drop-in `~basetool/.config/containers/containers.conf.d/50-basetool.conf` (the pasta `--map-guest-addr` pair, ADR-0196), the drop-in `60-events.conf` (podman's events in a file `basetool` can read, asserted through `podman info`; a change restarts the podman exporter, ADR-0403) and no main `~basetool/.config/containers/containers.conf`, which Podman 6 would read instead of the vendor one; the public-name alias drop-ins, the optional JVM truststore drop-in |
| `60-hardening.yml` | `hardening` | an OpenSCAP scan against `cis_server_l1` with the tailoring in `defaults/main.yml`; remediation only with `basetool_host_hardening_remediate: true`; removes and refuses a sudo `logfile` (REQ-OPS-016) |
| `65-firewall.yml` | `firewall` | firewalld default-deny (SSH only; 80/443 reach the edge through `70-edge.yml`'s redirect, which firewalld admits ahead of its zones), `cockpit` and `dhcpv6-client` closed, forwarding off, loopback trusted; the kernel network sysctls in `/etc/sysctl.d/90-basetool-network.conf` (no redirects on `all`, `default` and every interface by glob, so a NIC renamed during boot keeps them; `rp_filter`, martians logged), read back for every physical interface and asserted (ADR-0402); fail2ban's `sshd` and `recidive` jails from `fail2ban-server` and `-systemd`, banning through `nftables-multiport` / `nftables-allports` in fail2ban's own table ahead of firewalld, removing `fail2ban-firewalld`, the `fail2ban` meta package, `fail2ban-sendmail` and the `exim` they pulled in (REQ-OPS-053) |
| `70-edge.yml` | `edge` | the `inet basetool_edge` nftables table and the `basetool-edge-firewall.service` that loads it before the network: 80/tcp → 8080, 443/tcp+udp → 8443 for traffic from outside and from the host, and an egress limit that lets the edge's sockets reach only its health listener and the four loopback upstreams; asserts firewalld admits redirected traffic and opens none of the edge's own ports; removes haproxy, its configuration and the `http_port_t` labels it needed; reads the table back (REQ-SEC-093, ADR-0439) |

It deliberately does **not** write any secret: `basetool.env`, the keystore, `realm-export.json`, the two
rendered Redis ACL files, the GHCR pull token (it only warns if `deploy` cannot read it), `backup.env` and
`backup-store.crt`, and the monitoring secrets and certificates are operator-provided — see
[`docs/deployment.md` → *Secrets and host-only files*](../docs/deployment.md#secrets-and-host-only-files).
Nor does it start the first deploy: that is the operator's decision. Until the edge runs, the
redirected 80 and 443 refuse every connection.

## Before the role: the machine has to exist and let you in

[`cloud-init/hetzner-rocky10.yaml.example`](cloud-init/hetzner-rocky10.yaml.example) does that
and **nothing else** — the operator's key-only admin account (`greluc`, no password yet), two keys,
a package upgrade and one reboot into the new kernel. Two keys, because `root` and `greluc` are
password-locked and the console accepts no login: the operator's key is the way in when the
automation's cannot be used. Copy it to `cloud-init/hetzner-rocky10.yaml`, which git ignores, put
the operator's and the controller's public keys in, check both fingerprints, and paste it into
Hetzner's *Cloud config* field when creating the server. Root stays reachable by key (`disable_root: false`) for the first role run;
the role locks it in a second phase (below).

The restraint is the design: anything cloud-init configures that the role also configures exists in
two places, and two places drift.

One thing neither can defer: **the disk layout**. CIS wants `/var`, `/var/log`, `/var/log/audit`
and `/home` as separate filesystems, and on a cloud VM that is decided when the machine is created.

Firewalls: the production host runs **both** the provider's cloud firewall and `firewalld`, on
purpose — see [`PODMAN_HOST_BOOTSTRAP.md` §10](../docs/archive/PODMAN_HOST_BOOTSTRAP.md). The cloud
firewall is outside this role.

## Checking the role and obtaining a controller

Run `bash ansible/controller.sh check` from the repository root on Linux or WSL with Docker
Buildx. The build downloads only the pinned Python base and hash-checked wheels. The image
installs the tools and the three locked collections offline. The syntax check and
`ansible-lint --offline` run with networking disabled, with neither the local inventory nor
SSH credentials mounted. CI uses the same command. See the [pinning procedure](../docs/dependency-pins.md#ansible-controller).

For a Windows checkout with Docker Desktop running Linux containers and no WSL Docker socket,
run `wsl --distribution Ubuntu --exec bash ansible/controller.sh check-desktop` in PowerShell
from the repository root. This check uses `docker.exe` and translates the checkout path.
Provisioning requires a Linux Docker daemon reachable from the controller, such as Docker
Desktop with integration for that WSL distribution, so the SSH agent socket stays on Linux.

For provisioning, get the `sha256:…` digest from the successful **Sign the checked controller**
summary of [Ansible controller](../.github/workflows/ansible-controller.yml) on `main`. The
publisher checks that digest offline before a separate job signs it. The launcher verifies
the Cosign signature, the exact workflow identity and a fingerprint of the local build inputs.
Use Cosign 3, a trusted checkout on the WSL Linux filesystem and LF line endings. Sign in
to GHCR with read access if the package is private. A missing signature, a changed lock or
an unavailable image stops provisioning. There is no system Ansible fallback.

## Running it

Run the following examples from `ansible/`. Use a dedicated SSH agent containing only the
intended deployment identity. Verify the target host key out of band and record it in
`~/.ssh/known_hosts` first. The Linux container runs as UID 1000 and needs read access
to the checkout and inventory and access to the agent socket. The launcher mounts
the agent socket and known hosts only for the playbook command. Private keys stay outside
the container. Set `CONTROLLER_DIGEST` to the exact digest from the signed run.

```bash
cp inventory/hosts.yml.example inventory/hosts.yml   # fill it in; hosts.yml is gitignored
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit testing --check --diff
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit testing
```

Keep `scripts/` alongside `ansible/`. The launcher mounts both the role and its companion
scripts read-only, sets an explicit configuration file and excludes local collections.
Add `--ask-become-pass` for a password-protected sudo account.

**A new host gets a full, untagged run**, and a second run must report `changed=0`. Measured on the
production host 2026-09-18: first run `changed=25`, second `changed=0`.

> [!warning] A `--tags` run on a fresh host leaves exactly the half the deployer needs
> Audited on the production host 2026-09-20 after a `--tags scripts,selinux,observability` run: the
> scripts, the labels and the timers were right, while `/var/lib/basetool/deploy`, `/etc/basetool/deploy` and
> `/opt/basetool` still had the wrong owner and `/etc/basetool/env.d`, `/var/lib/basetool/backup`, the unit delivery
> directory and the lock tmpfiles did not exist. Tags are for changing a provisioned host, not for
> building one.

**Changing a provisioned host.** The operational scripts reach the host only this way — they are not
in the config bundle, so a merged change to `deploy.sh` is not on the host until the role runs:

```bash
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags deploy,scripts --check --diff
bash controller.sh playbook "$CONTROLLER_DIGEST" --limit production --tags deploy,scripts
```

`--tags observability` does the same for the collectors, `--tags edge` for the redirect and the
edge's egress limit, `--tags updates` for the security-update setup, `--tags epel` after a minor upgrade of the host, `--tags podman` for the alias and events drop-ins,
`--tags cosign` after a cosign pin bump. Each task file that needs the service user's uid looks it
up itself, so a tag-limited run does not depend on a skipped file.

## Root's lockout: two phases

[ADR-0308](../docs/adr/0308-operators-log-in-under-a-personal-account-and-root-never-over-ssh.md).
Root is locked only by a run that has just used the new way in, so a mistake leaves root's door
open instead of closing both.

1. **Account.** With `basetool_host_ssh_lock_root` unset (default `false`), as root or the old
   account: `bash controller.sh playbook "$CONTROLLER_DIGEST" --limit <host> --tags access`. It creates the account, its
   keys, its grants and the audit watches, and says what is still missing.
2. **Password.** As root on the host, interactively: `passwd greluc`. It goes into the password
   manager and nowhere else — not the inventory, not a file, not a chat. A host the CIS
   remediation has run on enforces `pwquality` (`minclass = 4`, `minlen = 14`, `maxrepeat = 3`,
   `maxsequence = 3`, `dictcheck`): generate it with upper case, lower case, digits **and**
   symbols. A password without one of the four classes fails at once with
   `BAD PASSWORD: … less than 4 character classes` and `Authentication token manipulation error`.
3. **Prove it by hand.** From each workstation: `ssh greluc@<host>`, then `sudo -v` (asks the
   password), `sudo -n -u basetool XDG_RUNTIME_DIR=/run/user/$(id -u basetool) podman ps` (asks nothing),
   `journalctl -u sshd -n 5` (no sudo). Keep this session open until step 5 is done.
4. **Lock.** Set `ansible_user: greluc` and `basetool_host_ssh_lock_root: true` for the host, then
   `bash controller.sh playbook "$CONTROLLER_DIGEST" --limit <host> --tags access -K --check --diff` and the same without
   `--check`. The role refuses the lock from any other session, and refuses it while the account
   has no password.
5. **Prove the lock.** In a **new** terminal: `ssh root@<host> true` is refused,
   `ssh greluc@<host> sudo -v` works, and
   `python scripts/check-conformance.py --ssh greluc@<host> --sudo --only ssh-root-login-refused`
   passes. Only then close the session from step 3.

`basetool_host_retired_admin_users: [sysadm]` in step 4 removes the cloud-init account and its
`NOPASSWD: ALL` grant in the same run.

From then on every run is `bash controller.sh playbook "$CONTROLLER_DIGEST" … -K` as `greluc`.

> [!note] `--check` on a FRESH host stops partway, and that is not a defect
> Many tasks read what earlier tasks install — the podman version floor, the SCAP datastream, the
> firewalld service. In check mode nothing was installed, so those reads find nothing. The role
> skips the ones it can and says so, but a dry run on an empty host still stops at the first task
> that needs a package to *exist*. `--check` earns its keep on an **already-provisioned** host,
> where it is the idempotence proof.

## The inventory

`inventory/hosts.yml.example` has both hosts. Override only what genuinely differs — every override
is a way for the rehearsal to stop rehearsing the real thing. The addresses of the real machines
are not in this public repository.

| Variable | Why it matters |
|---|---|
| `basetool_host_public_name_aliases` | **Required on every rootless host, production included** ([ADR-0196](../docs/adr/0196-a-rootless-host-aliases-its-own-public-names-to-the-container-gateway.md)). A container cannot reach the host through its own public address, so each public name a container dials — the frontend, ingest and grafana hosts — is aliased to `host-gateway`. `backend` is on the list for the OIDC issuer it resolves at startup, not for any vhost of its own. The first entry must match `BASETOOL_KEYCLOAK_HOST_ALIAS` in the host `basetool.env`. Empty removes the drop-ins, so a hand-written one does not survive the next run: put it here. |
| `basetool_host_public_name_aliases_v6` | the same names on the host's own public IPv6 address (Podman 6, ADR-0196 Amendment 3), for `blackbox-exporter` only |
| `basetool_host_edge_redirects`, `basetool_host_edge_health_port`, `basetool_host_edge_upstream_ports` | the defaults match the edge's listeners and the upstreams' loopback publishes in the generated units; change them only together with those. `basetool_host_edge_container_uid` must stay the edge image's uid, from which the role derives the host uid the egress limit names |
| `basetool_host_jvm_truststore_path` | only where the edge holds a privately signed certificate (testing); production sets nothing |
| `basetool_host_admin_user`, `basetool_host_admin_authorized_keys` | **Required.** The operator's login and its public keys; the role installs exactly these keys and no others |
| `basetool_host_ssh_lock_root` | `false` until the two-phase lockout above; then `true`, with `ansible_user` set to the admin account |
| `basetool_host_retired_admin_users` | accounts removed once root is locked — `[sysadm]` on both hosts |
| `basetool_host_fail2ban_ignoreip` | loopback by default; a management network belongs here, or the jail can lock out the only way in |
| `basetool_host_hardening_remediate` | `false` by default: scanning always, remediation only on a host you hold a snapshot of |
| `basetool_host_report_uid_map` | print the container→host uid translation the role used |

## The uid arithmetic

Under a user namespace the container's uid is not the host's. Measured with
`podman unshare cat /proc/self/uid_map`:

```
0       <uid of basetool>  1      <- container root = the service user itself
1         100000  65536      <- container uid N = base + N - 1
```

A hand-computed `110000` is silently wrong the day the subuid base changes, so the role **derives**
every host uid from `basetool_host_subuid_base` — the same variable that grants the range — and the
two cannot disagree. It also gets real idempotence, which a `command:` wrapping `podman unshare`
could not have. `basetool_host_report_uid_map: true` prints the translation for checking against
`podman unshare` on the host.

## What it asserts, and refuses to proceed without

**Podman >= 5.8.** Not for networking — that floor used to be 6.0, for
`rootless_port_forwarder="pasta"`, and
[ADR-0187](../docs/adr/0187-the-edge-learns-the-client-address-from-a-proxy-protocol-front-end.md)
removed the need for it. It is about **Quadlet**: podman 5.8.2 carries `Memory=`, `PidsLimit=`,
`ReadOnly=`, `DropCapability=`, `NoNewPrivileges=`, `AutoUpdate=` and `Notify=healthy`, while 5.4.2
has no `Memory=` at all. A Quadlet key that does not exist is not an error — the unit starts and the
limit is simply never applied — so the role also reads the shipped `podman-systemd.unit(5)` and
confirms `Memory=` is documented there.

Beyond that it refuses: a host that is not EL 10 or not on cgroup v2, SELinux not loaded, a web
console still listening on 9090, an inventory that still sets a variable of the retired haproxy
front end, a firewalld that would drop the redirected ports (`StrictForwardPorts=yes`) or a zone that
opens the edge's own ports, a kernel table that does not read back as written, a sudoers bridge that
parses but does not actually grant, an alloy that is up but cannot read the logs it ships, and a
fail2ban running without its jail. `/usr/bin/pesto` is no longer required — it was, while the
migration depended on the pasta forwarder.

## Acceptance

Not "the playbook ran cleanly". A host is accepted when
[`scripts/check-conformance.py`](../scripts/check-conformance.py) is green against it — with
`client-address-visible` the one that matters, because every other check can pass while the edge has
quietly become a single bucket for the entire internet, and `edge-firewall`, which reads the
redirect and the egress limit out of the kernel.

```bash
python scripts/check-conformance.py --ssh greluc@<host> --sudo
```

With **`--sudo`**: the container checks read the service user's store and `basetool.env` is
`0640 deploy:deploy`, so without root the login account sees an empty host. The suite asks for the
sudo password once, without echo, and hands it to `sudo -S` on each command's stdin; nothing is
cached on the host, and no other session of the account gains root from it (ADR-0308
Amendment 1). The external checks — `client-address-visible` among them —
describe whatever the public names resolve to, so they only speak for this host once DNS points at
it.
