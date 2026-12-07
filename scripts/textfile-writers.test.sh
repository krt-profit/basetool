#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEFAULTS="${HERE}/../ansible/roles/basetool_host/defaults/main.yml"
TEXTFILE_DIR=/var/lib/basetool/textfile

PASSED=0
FAILED=0
WORK="$(mktemp -d "${TMPDIR:-/tmp}/textfile-writers-test.XXXXXX")"
trap 'rm -rf "${WORK}"' EXIT

ok() {
  PASSED=$((PASSED + 1))
  printf '  ok    %s\n' "$*"
}
bad() {
  FAILED=$((FAILED + 1))
  printf '  FAIL  %s\n' "$*"
}

# Prints the values of every line of one key of a unit, joined by spaces.
values() {
  sed -n -E "s/^$2=(.*)$/\1/p" "$1" | tr '\n' ' ' | sed -E 's/ +$//'
}

# Prints why the unit cannot create files in the textfile directory that $2 owns, or nothing when it can.
writer_problem() {
  local unit=$1 owner=$2 user bounding ambient cap
  user=$(sed -n -E 's/^User=(.*)$/\1/p' "$unit" | tail -n 1)
  user=${user:-root}
  bounding=$(values "$unit" CapabilityBoundingSet)
  ambient=$(values "$unit" AmbientCapabilities)
  if grep -q '^ProtectSystem=strict' "$unit" && ! grep -Eq "^ReadWritePaths=(.* )?${TEXTFILE_DIR}( |$)" "$unit"; then
    echo "mounts the file system read-only (ProtectSystem=strict) without ${TEXTFILE_DIR} in ReadWritePaths"
    return
  fi
  if [ "$user" = "$owner" ]; then
    case "$bounding" in "~"*) return ;; esac
    for cap in $bounding; do
      case " ${ambient} " in
        *" ${cap} "*) ;;
        *)
          echo "runs as ${user} and keeps ${cap} in its bounding set without making it ambient, so it never holds it"
          return
          ;;
      esac
    done
    return
  fi
  if [ "$user" != root ]; then
    echo "runs as ${user}, neither ${owner}, who owns ${TEXTFILE_DIR}, nor root"
    return
  fi
  grep -q '^CapabilityBoundingSet=' "$unit" || return
  case "$bounding" in
    "~"*)
      case " ${bounding#\~} " in *" CAP_DAC_OVERRIDE "*) ;; *) return ;; esac
      ;;
    *)
      case " ${bounding} " in *" CAP_DAC_OVERRIDE "*) return ;; esac
      ;;
  esac
  echo "runs as root without CAP_DAC_OVERRIDE (bounding set: '${bounding}'), so it cannot create files in a directory ${owner} owns"
}

# Writes a fixture unit from its lines and prints its path.
fixture() {
  local name=$1
  shift
  printf '%s\n' '[Service]' "$@" >"${WORK}/${name}.service"
  printf '%s' "${WORK}/${name}.service"
}

expect() {
  local label=$1 want=$2 unit=$3 got
  got=$(writer_problem "$unit" deploy)
  if [ "$want" = writes ] && [ -z "$got" ]; then
    ok "$label"
  elif [ "$want" = refused ] && [ -n "$got" ]; then
    ok "$label: ${got}"
  else
    bad "$label - expected ${want}, got '${got}'"
  fi
}

printf '%s\n' "== the rule, on fixture units"
expect "root with CAP_NET_ADMIN alone" refused \
  "$(fixture root-net-admin User=root CapabilityBoundingSet=CAP_NET_ADMIN "ReadWritePaths=${TEXTFILE_DIR}")"
expect "root with its full capability set" writes \
  "$(fixture root-full User=root ProtectSystem=strict "ReadWritePaths=${TEXTFILE_DIR}")"
expect "a unit without User= runs as root" writes "$(fixture no-user "ExecStart=/bin/true")"
expect "root that keeps CAP_DAC_OVERRIDE" writes \
  "$(fixture root-dac User=root "CapabilityBoundingSet=CAP_NET_ADMIN CAP_DAC_OVERRIDE")"
expect "root with an empty bounding set" refused "$(fixture root-empty User=root CapabilityBoundingSet=)"
expect "root that drops CAP_DAC_OVERRIDE" refused \
  "$(fixture root-drop-dac User=root "CapabilityBoundingSet=~CAP_SYS_ADMIN CAP_DAC_OVERRIDE")"
expect "root that drops other capabilities" writes \
  "$(fixture root-drop-other User=root "CapabilityBoundingSet=~CAP_SYS_ADMIN CAP_NET_ADMIN")"
expect "the owner with an ambient CAP_NET_ADMIN" writes \
  "$(fixture owner-ambient User=deploy CapabilityBoundingSet=CAP_NET_ADMIN AmbientCapabilities=CAP_NET_ADMIN)"
expect "the owner with CAP_NET_ADMIN only in its bounding set" refused \
  "$(fixture owner-bounding User=deploy CapabilityBoundingSet=CAP_NET_ADMIN)"
expect "the owner with a deny-list bounding set" writes \
  "$(fixture owner-deny User=deploy "CapabilityBoundingSet=~CAP_SYS_ADMIN CAP_NET_ADMIN")"
expect "another user" refused "$(fixture other User=nobody)"
expect "a read-only file system without the directory" refused \
  "$(fixture strict-no-rw User=deploy ProtectSystem=strict ReadWritePaths=/var/log/basetool)"
expect "the directory among several writable paths" writes \
  "$(fixture strict-rw User=deploy ProtectSystem=strict "ReadWritePaths=/var/log/basetool ${TEXTFILE_DIR} /run/lock")"

printf '%s\n' "== who owns ${TEXTFILE_DIR}"
owner=$(sed -n -E 's/^basetool_host_deploy_user: *"?([a-z_][a-z0-9_-]*)"?$/\1/p' "$DEFAULTS")
if grep -qx 'basetool_host_data_dir: /var/lib/basetool' "$DEFAULTS" \
  && grep -qx 'basetool_host_textfile_dir: "{{ basetool_host_data_dir }}/textfile"' "$DEFAULTS"; then
  ok "the role's textfile directory is ${TEXTFILE_DIR}"
else
  bad "the role's textfile directory is not ${TEXTFILE_DIR}"
fi
if awk '/^basetool_host_deploy_user_dirs:/ { in_list = 1; next } in_list && !/^  - / { in_list = 0 } in_list' "$DEFAULTS" \
  | grep -qF '"{{ basetool_host_textfile_dir }}"'; then
  ok "the role gives the directory to the deploy user, ${owner:-?}"
else
  bad "the textfile directory is not among basetool_host_deploy_user_dirs"
fi
[ -n "$owner" ] || {
  bad "basetool_host_deploy_user is not set in ${DEFAULTS}"
  owner=deploy
}

printf '%s\n' "== every host unit that writes ${TEXTFILE_DIR}"
writers=0
for unit in "${HERE}"/basetool-*.service; do
  grep -qF "$TEXTFILE_DIR" "$unit" || continue
  writers=$((writers + 1))
  problem=$(writer_problem "$unit" "$owner")
  if [ -z "$problem" ]; then
    ok "$(basename "$unit")"
  else
    bad "$(basename "$unit") ${problem}"
  fi
done
if grep -qF "$TEXTFILE_DIR" "${HERE}/basetool-edge-firewall-metrics.service" && [ "$writers" -ge 7 ]; then
  ok "${writers} writers found, the edge firewall collector among them"
else
  bad "only ${writers} writers found; the scan no longer sees the units it must check"
fi

printf '\n%s\n' "-------------------------------------------------------------"
printf '%s\n' "${PASSED} passed, ${FAILED} failed"
[ "$FAILED" -eq 0 ] || exit 1
