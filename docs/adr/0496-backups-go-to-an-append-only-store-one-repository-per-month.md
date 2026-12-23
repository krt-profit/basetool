# ADR-0496 — Backups go to an append-only store, one repository per month

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`backup-recovery.md`](../specs/backup-recovery.md) (`REQ-OPS-008..012`,
  `REQ-OPS-074`) · runbook [`backup.md`](../backup.md) · supersedes the target, the transport and the
  retention of [ADR-0056](0056-offsite-encrypted-backup-to-nextcloud.md)

## Context

The Nextcloud that held the backups is shut down, and its repository is gone. The new target is a
machine of its own on the operator's hardware.

Two properties of the old design are worth changing with the target:

- **The host could delete its own backups.** `backup.sh` ran `restic forget --prune`, so whoever takes
  the host over could also remove every snapshot. Ransomware is a named reason for having backups.
- **`restic forget` needs the repository password.** A store that only appends cannot be cleaned up by
  the host. Whoever cleans it up with restic needs the password and the right to delete, and the store
  must never hold that password (REQ-OPS-008).

restic's documentation also warns that the counting rules (`--keep-daily`, `--keep-weekly`,
`--keep-monthly`) are unsafe on an append-only repository: a forged newer snapshot displaces a real one.

## Decision

1. **The target is restic's `rest-server`** with `--append-only --private-repos`, over TLS 1.3 against a
   pinned certificate, reachable only by the host and only through a private network. rclone is gone.
2. **Every UTC month has its own repository.** `RESTIC_REPOSITORY` is a prefix: `backup.sh` writes the
   databases and the host configuration to `<prefix>-YYYY-MM` and the weekly metrics to
   `<prefix>-metrics-YYYY-MM`.
3. **The store deletes whole expired months.** `scripts/backup-store-expire.sh` runs there daily and
   removes a month once its newest snapshot is 120 days old, the metrics after 35 days. It reads file
   times the store itself wrote and needs no password.
4. **It deletes nothing without a fresh backup.** If no database snapshot arrived within 48 hours, the
   run stops, so a stopped backup or a jumping clock never empties the store.
5. **The host checks the result.** After each upload `backup.sh` asks the store for months that must be
   gone and reports them as `basetool_backup_overdue_repositories`.

## Consequences

- A compromised host can add snapshots and stop adding them. It cannot delete or change one.
- The store holds no key. Taking it over, or a copy of it, gives encrypted blobs.
- Snapshots are no longer thinned out: every night of the last four months or more can be restored.
- Each month starts with a full upload, and deduplication ends at the month. The dumps are compressed
  and deduplicate little anyway.
- A restore has to name the month. The restore drill uses the current month, or the month before while
  the current one has no repository yet.
- A damaged repository affects one month.
- A new repository password can take effect with the next month without rewriting old ones.
- The oldest snapshot is about five months old when its month is deleted. Copies of the store add their
  own age: with four weekly copies the total stays at about six months, which is what the privacy
  policy states.

## Alternatives considered

- **`restic forget` on the store** — rejected: the password would lie beside the data and in every copy
  of the store.
- **A second machine that holds the password and may delete** — automatic as well, but one more machine
  to maintain that holds everything an attacker needs.
- **`restic forget` from the operator's workstation** — rejected by the owner: the clean-up has to run by
  itself.
- **Syncthing** — rejected: it replicates deletions and changes, so it is no protection against either.
- **A second `rest-server` without `--append-only` for the host** — rejected: it gives the host back the
  right to delete.
