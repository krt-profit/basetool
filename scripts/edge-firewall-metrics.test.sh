#!/usr/bin/env bash
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COLLECTOR="${HERE}/edge-firewall-metrics.py"
PY="${PYTHON:-python}"
command -v "$PY" >/dev/null 2>&1 || PY=python3

WORK="$(mktemp -d)"
STUB="${WORK}/nft"
FIXTURES="${WORK}/fixtures"
OUT="${WORK}/edge-firewall.prom"

PASSED=0
FAILED=0

cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT

say() { printf '%s\n' "$*"; }
ok() {
  PASSED=$((PASSED + 1))
  printf '  ok    %s\n' "$*"
}
bad() {
  FAILED=$((FAILED + 1))
  printf '  FAIL  %s\n' "$*"
}

assert_line() {
  local label=$1 pattern=$2
  if grep -Eq -- "$pattern" "$OUT"; then
    ok "$label"
  else
    bad "$label - no line matching /$pattern/"
  fi
}

assert_absent() {
  local label=$1 pattern=$2
  if grep -Eq -- "$pattern" "$OUT"; then
    bad "$label - unexpectedly found /$pattern/"
  else
    ok "$label"
  fi
}

mkdir -p "$FIXTURES"

cat >"$STUB" <<'STUB'
#!/usr/bin/env bash
scenario="${STUB_SCENARIO:-loaded}"
case "$scenario" in
  refused) echo "Error: Operation not permitted" >&2; exit 1 ;;
  garbage) echo "this is not nft's JSON"; exit 0 ;;
esac
case "$*" in
  "--json list tables inet")
    if [ "$scenario" = missing ]; then
      printf '{"nftables": [{"metainfo": {"json_schema_version": 1}}, {"table": {"family": "inet", "name": "firewalld", "handle": 1}}]}\n'
    else
      printf '{"nftables": [{"metainfo": {"json_schema_version": 1}}, {"table": {"family": "inet", "name": "firewalld", "handle": 1}}, {"table": {"family": "inet", "name": "basetool_edge", "handle": 7}}]}\n'
    fi
    ;;
  "--json list table inet basetool_edge")
    cat "${STUB_FIXTURES}/${scenario}.json"
    ;;
  *)
    echo "unexpected nft call: $*" >&2
    exit 3
    ;;
esac
STUB
chmod +x "$STUB"

base_chain() {
  printf '{"chain": {"family": "inet", "table": "basetool_edge", "name": "%s", "handle": 1, "type": "%s", "hook": "%s", "prio": 0, "policy": "accept"}}' "$1" "$2" "$3"
}
regular_chain() {
  printf '{"chain": {"family": "inet", "table": "basetool_edge", "name": "%s", "handle": 1}}' "$1"
}
rule() {
  printf '{"rule": {"family": "inet", "table": "basetool_edge", "chain": "%s", "handle": 2, "expr": [%s]}}' "$1" "$2"
}

redirect() {
  printf '{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "%s", "field": "dport"}}, "right": %s}}, {"redirect": {"port": %s}}' "$1" "$2" "$3"
}
REDIRECT="$(redirect tcp 443 8443)"
REDIRECT_HTTP="$(redirect tcp 80 8080)"
REDIRECT_QUIC="$(redirect udp 443 8443)"
SKUID='{"match": {"op": "==", "left": {"meta": {"key": "skuid"}}, "right": 100100}}'
JUMP='{"jump": {"target": "edge_only"}}'
ESTABLISHED='{"match": {"op": "in", "left": {"ct": {"key": "state"}}, "right": ["established", "related"]}}, {"accept": null}'
ALLOW='{"match": {"op": "==", "left": {"meta": {"key": "oifname"}}, "right": "lo"}}, {"accept": null}'
REJECT='{"counter": "edge_egress_refused"}, {"reject": {"type": "icmpx", "expr": "port-unreachable"}}'
COUNTER='{"counter": {"family": "inet", "name": "edge_egress_refused", "table": "basetool_edge", "handle": 3, "packets": 7, "bytes": 420}}'

fixture() {
  local name=$1 inbound_hook=$2 egress_rule=$3 last_rule=$4 counter=$5
  {
    printf '{"nftables": [{"metainfo": {"json_schema_version": 1}}, '
    printf '{"table": {"family": "inet", "name": "basetool_edge", "handle": 7}}, '
    [ -n "$counter" ] && printf '%s, ' "$counter"
    base_chain redirect_inbound nat "$inbound_hook"
    printf ', '
    base_chain redirect_local nat output
    printf ', '
    base_chain edge_egress filter output
    printf ', '
    regular_chain edge_only
    printf ', '
    rule redirect_inbound "$REDIRECT"
    printf ', '
    rule redirect_inbound "$REDIRECT_HTTP"
    printf ', '
    rule redirect_inbound "$REDIRECT_QUIC"
    printf ', '
    rule redirect_local "$REDIRECT"
    printf ', '
    rule edge_egress "$egress_rule"
    printf ', '
    rule edge_only "$ESTABLISHED"
    printf ', '
    rule edge_only "$last_rule"
    printf ']}\n'
  } >"${FIXTURES}/${name}.json"
}

fixture loaded prerouting "${SKUID}, ${JUMP}" "$REJECT" "$COUNTER"
fixture no-counter prerouting "${SKUID}, ${JUMP}" "$REJECT" ""
fixture falls-through prerouting "${SKUID}, ${JUMP}" "$ALLOW" "$COUNTER"
fixture everyone prerouting "$JUMP" "$REJECT" "$COUNTER"
fixture wrong-hook input "${SKUID}, ${JUMP}" "$REJECT" "$COUNTER"

# The socket tables of /proc/net: 0x20FB is 8443, 0x1F90 8080, 0x0016 22; st 0A is a TCP
# listener, 07 a bound UDP socket, 01 an established connection.
PROC="${WORK}/proc-net"
mkdir -p "$PROC"
TCP_HEADER='  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode'
UDP_HEADER='  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode ref pointer drops'
socket_line() {
  printf '   %s: %s %s %s 00000000:00000000 00:00000000 00000000 %s        0 %s 1 0000000000000000 100 0 0 10 0\n' \
    "$1" "$2" "$3" "$4" "$5" "$6"
}
write_proc() {
  local foreign_owner=$1
  {
    printf '%s\n' "$TCP_HEADER"
    socket_line 0 00000000:20FB 00000000:0000 0A 100100 1001
    socket_line 1 00000000:1F90 00000000:0000 0A 100100 1002
    socket_line 2 00000000:0016 00000000:0000 0A 0 1003
    socket_line 3 0100007F:20FB 0200007F:C350 01 100100 1004
  } >"${PROC}/tcp"
  {
    printf '%s\n' "$TCP_HEADER"
    socket_line 0 00000000000000000000000000000000:20FB 00000000000000000000000000000000:0000 0A 100100 1005
    [ -n "$foreign_owner" ] \
      && socket_line 1 00000000000000000000000001000000:1F90 00000000000000000000000000000000:0000 0A "$foreign_owner" 1006
  } >"${PROC}/tcp6"
  {
    printf '%s\n' "$UDP_HEADER"
    socket_line 0 00000000:20FB 00000000:0000 07 100100 1007
    socket_line 1 00000000:20FB 00000000:0000 07 100100 1008
    socket_line 2 00000000:1F90 00000000:0000 07 0 1009
  } >"${PROC}/udp"
  printf '%s\n' "$UDP_HEADER" >"${PROC}/udp6"
}
write_proc ""

collect() {
  STUB_SCENARIO=$1 STUB_FIXTURES="$FIXTURES" "$PY" "$COLLECTOR" --nft "$STUB" --proc-net "$PROC" "${@:2}"
}

chain_value() {
  sed -n "s/^basetool_edge_firewall_chain_loaded{chain=\"$1\"} //p" "$OUT"
}

expect_chains() {
  local scenario=$1 want=$2 got="" name
  for name in edge_egress edge_only redirect_inbound redirect_local; do
    got="${got}${name}=$(chain_value "$name") "
  done
  if [ "$got" = "$want" ]; then
    ok "${scenario}: ${want}"
  else
    bad "${scenario}: expected ${want}, got ${got}"
  fi
}

say "== a loaded table reports every chain and the refused packets =="
RUN_OUT="$(collect loaded --output "$OUT" 2>&1)"
RUN_RC=$?
if [ "$RUN_RC" -eq 0 ]; then ok "exits 0"; else bad "exits 0 (rc=${RUN_RC}): ${RUN_OUT}"; fi
expect_chains loaded "edge_egress=1 edge_only=1 redirect_inbound=1 redirect_local=1 "
assert_line "TYPE of the chain gauge" '^# TYPE basetool_edge_firewall_chain_loaded gauge$'
assert_line "the refused packets are a counter" '^# TYPE basetool_edge_firewall_egress_refused_packets_total counter$'
assert_line "the counter carries nft's packet count" '^basetool_edge_firewall_egress_refused_packets_total 7$'
assert_line "the run is stamped" '^basetool_edge_firewall_metrics_timestamp_seconds [0-9]+$'
case "$RUN_OUT" in
  *"every chain loaded") ok "the run says every chain is loaded and names no foreign socket" ;;
  *) bad "the run says every chain is loaded and names no foreign socket - got: ${RUN_OUT}" ;;
esac
assert_line "the redirect listeners are a gauge" '^# TYPE basetool_edge_firewall_redirect_listeners gauge$'
assert_line "listening and bound sockets on 8080/tcp, 8443/tcp and 8443/udp count, other ports and states do not" \
  '^basetool_edge_firewall_redirect_listeners\{owner="edge"\} 5$'
assert_line "no socket on a redirect target belongs to anyone else" \
  '^basetool_edge_firewall_redirect_listeners\{owner="other"\} 0$'

say ""
say "== a socket on a redirect target outside the egress limit is counted and named =="
write_proc 1000
RUN_OUT="$(collect loaded --output "$OUT" 2>&1)"
assert_line "a foreign listener on 8080/tcp counts as other" \
  '^basetool_edge_firewall_redirect_listeners\{owner="other"\} 1$'
case "$RUN_OUT" in
  *"1 socket(s) on a redirect target outside the egress limit"*) ok "the run names it" ;;
  *) bad "the run names it - got: ${RUN_OUT}" ;;
esac
write_proc ""
collect everyone --output "$OUT" >/dev/null 2>&1
assert_line "without a limited uid every socket on a target counts as other" \
  '^basetool_edge_firewall_redirect_listeners\{owner="other"\} 5$'
rm "${PROC}/tcp6"
collect loaded --output "$OUT" >/dev/null 2>&1
assert_line "a kernel without tcp6 counts the IPv4 and UDP sockets" \
  '^basetool_edge_firewall_redirect_listeners\{owner="edge"\} 4$'
write_proc ""

say ""
say "== a missing table is an alarm, not an error =="
RUN_OUT="$(collect missing --output "$OUT" 2>&1)"
RUN_RC=$?
if [ "$RUN_RC" -eq 0 ]; then ok "exits 0"; else bad "exits 0 (rc=${RUN_RC}): ${RUN_OUT}"; fi
expect_chains missing "edge_egress=0 edge_only=0 redirect_inbound=0 redirect_local=0 "
assert_absent "no counter without a table" '^basetool_edge_firewall_egress_refused_packets_total'
assert_absent "no listeners without a table" '^basetool_edge_firewall_redirect_listeners'
assert_line "the run is still stamped" '^basetool_edge_firewall_metrics_timestamp_seconds [0-9]+$'
case "$RUN_OUT" in
  *"chains not loaded: edge_egress, edge_only, redirect_inbound, redirect_local"*) ok "the run names the missing chains" ;;
  *) bad "the run names the missing chains - got: ${RUN_OUT}" ;;
esac

say ""
say "== a chain counts only with its hook and the rule that decides it =="
collect falls-through --output "$OUT" >/dev/null 2>&1
expect_chains falls-through "edge_egress=1 edge_only=0 redirect_inbound=1 redirect_local=1 "
collect everyone --output "$OUT" >/dev/null 2>&1
expect_chains everyone "edge_egress=0 edge_only=1 redirect_inbound=1 redirect_local=1 "
collect wrong-hook --output "$OUT" >/dev/null 2>&1
expect_chains wrong-hook "edge_egress=1 edge_only=1 redirect_inbound=0 redirect_local=1 "
collect no-counter --output "$OUT" >/dev/null 2>&1
expect_chains no-counter "edge_egress=1 edge_only=1 redirect_inbound=1 redirect_local=1 "
assert_absent "a table without the named counter reports no counter" '^basetool_edge_firewall_egress_refused_packets_total'

say ""
say "== the file is written the way a scraped file has to be =="
collect loaded --output "$OUT" >/dev/null 2>&1
if find "$WORK" -maxdepth 1 -name '.*.tmp' | grep -q .; then
  bad "no temporary file is left behind"
else
  ok "no temporary file is left behind"
fi
if [ "$(tail -c 1 "$OUT" | od -An -c | tr -d ' ')" = "\\n" ]; then
  ok "ends with a newline"
else
  bad "ends with a newline"
fi

say ""
say "== nft that cannot be read leaves the last file and fails =="
BEFORE="$(cat "$OUT")"
for scenario in refused garbage; do
  if collect "$scenario" --output "$OUT" >/dev/null 2>&1; then
    bad "${scenario}: exits non-zero"
  else
    ok "${scenario}: exits non-zero"
  fi
  if [ "$(cat "$OUT")" = "$BEFORE" ]; then
    ok "${scenario}: the last file stays as it was"
  else
    bad "${scenario}: the last file stays as it was"
  fi
done
if "$PY" "$COLLECTOR" --nft "${WORK}/no-such-nft" --dry-run >/dev/null 2>&1; then
  bad "a missing nft is an error"
else
  ok "a missing nft is an error"
fi
printf 'not a socket table line\n' >>"${PROC}/udp"
if collect loaded --output "$OUT" >/dev/null 2>&1; then
  bad "an unreadable socket table: exits non-zero"
else
  ok "an unreadable socket table: exits non-zero"
fi
if [ "$(cat "$OUT")" = "$BEFORE" ]; then
  ok "an unreadable socket table: the last file stays as it was"
else
  bad "an unreadable socket table: the last file stays as it was"
fi
write_proc ""

say ""
say "== invocation =="
collect loaded >/dev/null 2>&1
RC=$?
if [ "$RC" -eq 2 ]; then ok "--output is required without --dry-run"; else bad "--output is required without --dry-run (rc=${RC})"; fi
if collect loaded --output /does/not/exist/x.prom >/dev/null 2>&1; then
  bad "an unwritable output is an error"
else
  ok "an unwritable output is an error"
fi
DRY="$(collect loaded --dry-run 2>/dev/null)"
case "$DRY" in
  *'basetool_edge_firewall_chain_loaded{chain="edge_only"} 1'*) ok "--dry-run prints the exposition text" ;;
  *) bad "--dry-run prints the exposition text" ;;
esac

say ""
say "== Prometheus itself accepts the output =="
if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
  if docker run --rm -i --entrypoint promtool prom/prometheus:v3.16.0 check metrics <"$OUT" \
    >/dev/null 2>&1; then
    ok "promtool check metrics accepts the file"
  else
    bad "promtool check metrics accepts the file"
    docker run --rm -i --entrypoint promtool prom/prometheus:v3.16.0 check metrics <"$OUT" 2>&1 \
      | sed 's/^/      /' | head -10
  fi
else
  say "  skip  promtool leg - docker is not available here"
fi

say ""
say "-------------------------------------------------------------"
say "${PASSED} passed, ${FAILED} failed"
[ "$FAILED" -eq 0 ] || exit 1
