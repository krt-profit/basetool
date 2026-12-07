#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
#
# Self-test of the private-detail rules in .gitleaks.toml (REQ-SEC-094): each case plants one line
# in a file of its own and compares the rule ids gitleaks reports. Needs gitleaks and jq on PATH.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG="${REPO_ROOT}/.gitleaks.toml"
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

for tool in gitleaks jq; do
  command -v "${tool}" >/dev/null 2>&1 || {
    echo "${tool} is not on PATH" >&2
    exit 2
  }
done

tests_run=0
tests_failed=0

# Plants one line in a file named $4 (default planted.md) and expects exactly the rule ids in $2.
expect() {
  local label="$1" want="$2" line="$3" name="${4:-planted.md}"
  local dir="${WORK}/case-${tests_run}" got
  tests_run=$((tests_run + 1))
  mkdir -p "$(dirname "${dir}/scan/${name}")"
  printf '%s\n' "${line}" >"${dir}/scan/${name}"
  (cd "${dir}/scan" && gitleaks dir . --config "${CONFIG}" --no-banner --log-level error \
    --report-format json --report-path "${dir}/report.json" --exit-code 0)
  got="$(jq -r '[.[].RuleID] | unique | join(" ")' "${dir}/report.json")"
  if [[ ${got} == "${want}" ]]; then
    printf '  ok    %s\n' "${label}"
  else
    tests_failed=$((tests_failed + 1))
    printf '  FAIL  %s: got [%s], want [%s]\n' "${label}" "${got}" "${want}"
  fi
}

printf 'gitleaks private-detail rules self-test\n'

expect 'a Nextcloud share link' private-share-link \
  'The screenshots are in [the share](https://cloud.example.org/s/AbCdEfGhIjKlMnO).'
expect 'an ownCloud share link through index.php' private-share-link \
  'https://files.example.org/index.php/s/Zx9Yw8Xv7Ut6Sr5'
expect 'a Google Drive file link' private-share-link \
  'https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrSt/view'
expect 'a Dropbox link' private-share-link \
  'https://www.dropbox.com/scl/fi/abc123def456/notes.txt'
expect 'a UniFi Drive link' private-share-link \
  'https://drop.ui.com/abcdef0123456789'
expect 'a Windows profile path' workstation-user-path \
  'The export lands in C:\Users\someone\Documents\export.json.'
expect 'a Windows profile path escaped in a string' workstation-user-path \
  'path = "C:\\Users\\someone\\AppData"'
expect 'a Windows profile path with forward slashes' workstation-user-path \
  'D:/Users/someone/notes'
expect 'a macOS profile path' workstation-user-path \
  'open /Users/someone/Desktop/notes.txt'
expect 'an SSH public key with its comment' ssh-public-key-identity \
  'ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIPlantedPlantedPlantedPlantedPlantedPlant someone@workstation'
expect 'an ECDSA SSH public key inside YAML' ssh-public-key-identity \
  '      - ecdsa-sha2-nistp256 AAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlzdHAyNTYPlantedPlantedPlanted'
expect 'a home-network address' ipv4-address \
  'The NAS answers on 192.168.77.10.'
expect 'a private address outside the docs range 10.0.0.0/16' ipv4-address \
  'route 10.42.0.0/24 via 10.42.0.1'
expect 'a carrier-grade NAT address' ipv4-address \
  'reach the host at 100.101.102.103'
expect 'a public address at the end of a sentence' ipv4-address \
  'The host is 93.184.216.34.'
expect 'an address in a shell script' ipv4-address \
  'ADDR=192.168.77.10' planted.sh
expect 'a global IPv6 prefix' ipv6-address \
  'The LAN is 2a00:1:2::/64.'
expect 'a random ULA' ipv6-address \
  'fd12:3456:789a::1'
expect 'an IPv6 address written in full' ipv6-address \
  'listen [2a00:1:2:3:4:5:6:7]:443'

expect 'documentation addresses pass' '' \
  'Clients 203.0.113.7, 198.51.100.10 and 192.0.2.1 reach 10.0.1.10.'
expect 'loopback, unspecified, link-local and container addresses pass' '' \
  'bind 127.0.0.1:8080 and 0.0.0.0, gateway 169.254.1.2, compose 172.28.15.1, podman 10.89.0.1'
expect 'the base addresses of the private blocks pass' '' \
  'ip_network("172.16.0.0/12"), ip_network("192.168.0.0/16")'
expect 'public resolvers pass' '' \
  'resolver 1.1.1.1 9.9.9.9 [2606:4700:4700::1111]'
expect 'Java versions pass' '' \
  'Temurin 27.0.1.1 replaces 25.0.4.1+1.'
expect 'section numbers pass' '' \
  'the OIDC Core 3.1.2.6 error set'
expect 'an OID passes' '' \
  'enterprise arc 1.3.6.1.4.1.311'
expect 'documentation and project IPv6 prefixes pass' '' \
  'host 2001:db8:6462::1/64, compose fd00:28:3::1, pasta fd00:169:254::2'
expect 'a log timestamp passes' '' \
  '127.0.0.1 - - [07/Dec/2026:13:00:00 +0000] "GET / HTTP/2.0" 200'
expect 'placeholder profile paths pass' '' \
  'C:\Users\<you>\notes, %USERPROFILE%\notes, C:\Users\Public\notes'
expect 'an elided profile path in parentheses passes' '' \
  'the Windows form (C:/Users/...) is refused'
expect 'a four-part library version in the version catalog passes' '' \
  'sqlite-jdbc = "3.40.1.1"' gradle/libs.versions.toml
expect 'a four-part library version in the dependency-pin table passes' '' \
  '| org.xerial:sqlite-jdbc | 3.40.1.1 | pinned |' docs/dependency-pins.md
expect 'an address in another TOML file is reported' ipv4-address \
  'host = "192.168.77.10"' config/planted.toml
expect 'a placeholder SSH key passes' '' \
  '      - ssh-ed25519 AAAA... operator@workstation'
expect 'a REST path passes' '' \
  'GET /users/me and /Users is not a profile here'
expect 'an address in Java code is out of scope' '' \
  'String peer = "192.168.77.10";' Planted.java
expect 'a line marked as a deliberate exception passes' '' \
  '    ("172.2.3.4", False, "outside RFC 1918"),  # gitleaks:allow' planted.py

printf '%d run, %d failed\n' "${tests_run}" "${tests_failed}"
[[ ${tests_failed} -eq 0 ]]
