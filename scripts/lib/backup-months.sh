# shellcheck shell=bash

# One restic repository per kind and UTC month (REQ-OPS-074): core holds the databases and the host
# configuration, metrics holds the Prometheus TSDB.
backup_kinds() {
  printf '%s\n' core metrics
}

# Days after its newest snapshot at which a month's repository is deleted.
: "${BACKUP_KEEP_DAYS_CORE:=120}"
: "${BACKUP_KEEP_DAYS_METRICS:=35}"

backup_keep_days() {
  case "$1" in
    core) printf '%s\n' "${BACKUP_KEEP_DAYS_CORE}" ;;
    metrics) printf '%s\n' "${BACKUP_KEEP_DAYS_METRICS}" ;;
    *) return 1 ;;
  esac
}

backup_repository() {
  local prefix="$1" kind="$2" month="$3"
  case "${kind}" in
    core) printf '%s-%s\n' "${prefix}" "${month}" ;;
    metrics) printf '%s-metrics-%s\n' "${prefix}" "${month}" ;;
    *) return 1 ;;
  esac
}

backup_month() {
  date -u -d "@$1" +%Y-%m
}

backup_month_before() {
  date -u -d "$1-01 -1 month" +%Y-%m
}

# Prints the repositories the store must have deleted by <now>, newest first. The grace covers the
# store's daily run and its pause while no fresh backup arrives.
backup_overdue_repositories() {
  local prefix="$1" kind="$2" now="$3" grace_days=4 months=12
  local keep_days month closed
  keep_days="$(backup_keep_days "${kind}")" || return 1
  month="$(backup_month "${now}")"
  while ((months > 0)); do
    closed="$(date -u -d "${month}-01 +1 month" +%s)"
    if ((now - closed > (keep_days + grace_days) * 86400)); then
      backup_repository "${prefix}" "${kind}" "${month}"
      months=$((months - 1))
    fi
    month="$(backup_month_before "${month}")"
  done
}
