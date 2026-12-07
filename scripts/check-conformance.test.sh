#!/usr/bin/env bash
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SUITE="${HERE}/check-conformance.py"
PY="${PYTHON:-python}"
command -v "$PY" >/dev/null 2>&1 || PY=python3

WORK="$(mktemp -d)"
HTTPS_PORT="${CONFORMANCE_TEST_HTTPS_PORT:-18443}"
HTTP_PORT="${CONFORMANCE_TEST_HTTP_PORT:-18080}"
FIXTURE_PID=""

PASSED=0
FAILED=0
RED_COVERED=""

say() { printf '%s\n' "$*"; }
ok() {
  PASSED=$((PASSED + 1))
  printf '  ok    %s\n' "$*"
}
bad() {
  FAILED=$((FAILED + 1))
  printf '  FAIL  %s\n' "$*"
}

stop_fixture() {
  if [ -n "$FIXTURE_PID" ]; then
    kill "$FIXTURE_PID" 2>/dev/null
    wait "$FIXTURE_PID" 2>/dev/null
    FIXTURE_PID=""
  fi
}

cleanup() {
  stop_fixture
  rm -rf "$WORK"
}
trap cleanup EXIT

gen_cert() {
  local name=$1 days=$2
  MSYS2_ARG_CONV_EXCL="/CN=" openssl req -x509 -newkey rsa:2048 -nodes \
    -keyout "${WORK}/${name}.key" -out "${WORK}/${name}.crt" -days "$days" \
    -subj "/CN=localhost/O=basetool conformance self-test NOT FOR PRODUCTION" \
    -addext "subjectAltName=DNS:localhost,IP:127.0.0.1,IP:0:0:0:0:0:0:0:1" \
    >/dev/null 2>&1 || return 1
}

say "generating throwaway TLS material in ${WORK}"
gen_cert primary 3650 || {
  say "openssl failed - is it on PATH?"
  exit 2
}
gen_cert secondary 3650 || exit 2
gen_cert expiring 1 || exit 2
cat "${WORK}/primary.crt" "${WORK}/secondary.crt" "${WORK}/expiring.crt" >"${WORK}/bundle.pem"

cat >"${WORK}/fixture.py" <<'FIXTURE'
"""A scriptable loopback HTTPS/HTTP fixture for the conformance suite's self-test."""
import argparse
import http.server
import socket
import ssl
import sys
import threading

class Handler(http.server.BaseHTTPRequestHandler):
    """Answers with whatever status the scenario asked for."""

    protocol_version = "HTTP/1.1"
    status_root = 200
    status_other = 200

    def log_message(self, *args):
        """Swallow the fixture's own request log."""

    def do_GET(self):  # noqa: N802 - BaseHTTPRequestHandler's spelling
        """Answer the configured status, with a Location when it is a redirect."""
        status = self.status_root if self.path == "/" else self.status_other
        if 300 <= status < 400:
            self.send_response(status)
            self.send_header("Location", "https://localhost/")
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        body = b"fixture\n"
        self.send_response(status)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

class Server(http.server.ThreadingHTTPServer):
    """A threading server that can be pinned to one address family."""

    daemon_threads = True
    allow_reuse_address = True

def serve(family, addr, port, ctx, handler):
    """Start one listener thread.

    Args:
        family: ``socket.AF_INET`` or ``socket.AF_INET6``.
        addr: the loopback address to bind.
        port: the port to bind.
        ctx: an ``SSLContext`` to wrap the listener with, or ``None`` for plain HTTP.
        handler: the request handler class.

    Returns:
        The started thread, or ``None`` when that address could not be bound.
    """
    Server.address_family = family
    try:
        srv = Server((addr, port), handler)
    except OSError as exc:
        print(f"fixture: cannot bind {addr}:{port} ({exc})", file=sys.stderr)
        return None
    if ctx:
        srv.socket = ctx.wrap_socket(srv.socket, server_side=True)
    thread = threading.Thread(target=srv.serve_forever, daemon=True)
    thread.start()
    return thread

def main():
    """Parse the scenario flags, start the listeners and block."""
    p = argparse.ArgumentParser()
    p.add_argument("--https-port", type=int, required=True)
    p.add_argument("--http-port", type=int, required=True)
    p.add_argument("--cert", required=True)
    p.add_argument("--key", required=True)
    p.add_argument("--sni-cert")
    p.add_argument("--sni-key")
    p.add_argument("--sni-name", default="localhost")
    p.add_argument("--status-root", type=int, default=200)
    p.add_argument("--status-other", type=int, default=200)
    p.add_argument("--http-status", type=int, default=308)
    p.add_argument("--no-v6", action="store_true")
    args = p.parse_args()

    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.load_cert_chain(args.cert, args.key)
    if args.sni_cert:
        alt = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        alt.load_cert_chain(args.sni_cert, args.sni_key)

        def pick(sock, name, _ctx):
            """Serve the alternate certificate for one SNI name, the default otherwise."""
            if name == args.sni_name:
                sock.context = alt

        ctx.sni_callback = pick

    class TLSHandler(Handler):
        """The HTTPS handler, carrying this scenario's statuses."""

        status_root = args.status_root
        status_other = args.status_other

    class PlainHandler(Handler):
        """The plain-HTTP handler, which answers one status for every path."""

        status_root = args.http_status
        status_other = args.http_status

    started = [serve(socket.AF_INET, "127.0.0.1", args.https_port, ctx, TLSHandler),
               serve(socket.AF_INET, "127.0.0.1", args.http_port, None, PlainHandler)]
    if not args.no_v6:
        started.append(serve(socket.AF_INET6, "::1", args.https_port, ctx, TLSHandler))
        started.append(serve(socket.AF_INET6, "::1", args.http_port, None, PlainHandler))
    if not any(started):
        sys.exit("fixture: nothing could be bound")
    print("fixture: ready", flush=True)
    threading.Event().wait()

if __name__ == "__main__":
    main()
FIXTURE

cat >"${WORK}/hoststub.sh" <<'STUB'
#!/usr/bin/env bash
cmd="${1:-}"
scenario="${STUB_SCENARIO:-healthy}"

case "$cmd" in
  "cd /; "*) ;;
  *) echo "hoststub: command did not arrive rooted at / -- see HostRunner.run in check-conformance.py" >&2
     exit 1 ;;
esac

[ -n "${STUB_ARGV_LOG:-}" ] && printf '%s\n' "$cmd" >> "$STUB_ARGV_LOG"

case "$cmd" in
  *"sudo -k -S -p '' bash -c "*)
    IFS= read -r pw || pw=
    if [ "$pw" != "${STUB_SUDO_PASSWORD:-stub-sudo-pw}" ]; then
      echo "sudo: 1 incorrect password attempt" >&2
      exit 1
    fi
    case "$cmd" in *"bash -c 'cd /; true'") exit 0 ;; esac
    ;;
esac

emit_prom() { printf '[%s]\n' "$1"; }
sample() { printf '{"metric":{%s},"value":[0,"%s"]}' "$1" "$2"; }
# Redis listens on TLS only: a redis-cli without the units' own TLS client flags gets its
# connection reset, as on a real host.
redis_cli_without_tls() {
  local rest=$cmd
  while [[ $rest == *"redis-cli"* ]]; do
    rest=${rest#*redis-cli}
    [[ $rest == " ${STUB_REDIS_TLS_FLAGS} "* ]] || return 0
  done
  return 1
}
image_info() { sample "\"__name__\":\"podman_image_info\",\"id\":\"$1\",\"repository\":\"ghcr.io/example/$2\"" 1; }
build_info() { sample "\"__name__\":\"$1\",\"revision\":\"x\",\"version\":\"$2\"" 1; }

case "$cmd" in
  *"PRIVATE KEY-----"*)
    leaf=1111111111111111111111111111111111111111111111111111111111111111
    ca=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
    old_ca=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
    printf 'key %s /etc/basetool/secrets/tls/db-backend.key\n' "$leaf"
    case "$scenario" in
      ca-key-on-host)   printf 'key %s /etc/basetool/secrets/tls/looks harmless.pem\n' "$old_ca" ;;
      ca-key-encrypted) printf 'key unreadable /etc/basetool/secrets/tls/enc.key\n' ;;
    esac
    if [ "$scenario" != no-ca-cert ]; then
      printf 'ca %s /etc/basetool/secrets/tls/ca.crt\n' "$ca"
      printf 'ca %s /etc/basetool/monitoring/certs/basetool-ca.crt\n' "$ca"
      printf 'ca %s /etc/basetool/monitoring/certs/basetool-ca.crt\n' "$old_ca"
    fi
    ;;
  *"find /etc/basetool/secrets/tls -maxdepth 1"*)
    [ "$scenario" = tls-dir-missing ] && exit 0
    tls=/etc/basetool/secrets/tls
    printf 'd 1000 755 %s\n' "$tls"
    printf 'f 0 644 %s/ca.crt\nf 0 644 %s/truststore.p12\nf 0 644 %s/db-backend.crt\n' "$tls" "$tls" "$tls"
    case "$scenario" in
      tls-key-readable)  printf 'f 1000 644 %s/db-backend.key\nf 0 640 %s/backend.p12\n' "$tls" "$tls" ;;
      tls-key-root)      printf 'f 0 640 %s/db-backend.key\nf 0 640 %s/backend.p12\n' "$tls" "$tls" ;;
      tls-store-written) printf 'f 1000 640 %s/db-backend.key\nf 0 660 %s/backend.p12\n' "$tls" "$tls" ;;
      tls-trust-written) printf 'f 1000 640 %s/db-backend.key\nf 0 640 %s/backend.p12\nf 0 666 %s/ca-bundle.crt\n' "$tls" "$tls" "$tls" ;;
      *)                 printf 'f 1000 640 %s/db-backend.key\nf 0 640 %s/backend.p12\n' "$tls" "$tls" ;;
    esac
    ;;
  *"f=/etc/basetool/monitoring/secrets/prometheus-web.yml; t=/opt/basetool/monitoring/prometheus/web-tls.yml"*)
    case "$scenario" in
      web-tls-differs) echo differs ;;
      web-no-auth)     echo no-auth ;;
      web-missing)     echo missing ;;
      *)               echo same ;;
    esac
    ;;
  *"command -v podman"*)
    echo "${STUB_RUNTIME:-podman}"
    ;;
  *"SSH_CONNECTION"*)
    echo ""
    ;;
  *"inspect edge --format"*"LogConfig.Type"*)
    echo "${STUB_LOG_DRIVER:-journald}"
    ;;
  *"podman logs edge"*"--since 60m"*|*"journalctl CONTAINER_NAME=edge"*"60 min ago"*)
    case "$scenario" in
      single-bucket)
        echo "172.28.15.1 - - [16/Sep/2026:13:00:00 +0000] \"GET / HTTP/1.1\" 200"
        echo "172.28.15.1 - - [16/Sep/2026:13:00:01 +0000] \"GET /x HTTP/1.1\" 200"
        echo "2026/09/17 22:10:02 [notice] 1#1: using the \"epoll\" event method"
        echo "edge: starting nginx"
        ;;
      *)
        echo "203.0.113.42 - - [16/Sep/2026:13:00:00 +0000] \"GET / HTTP/1.1\" 200"
        echo "198.51.100.7 - - [16/Sep/2026:13:00:01 +0000] \"GET /x HTTP/1.1\" 200"
        echo "2026/09/17 22:10:02 [notice] 1#1: using the \"epoll\" event method"
        ;;
    esac
    ;;
  *"podman logs edge"*|*"journalctl CONTAINER_NAME=edge"*)
    case "$scenario" in
      no-log-line)  printf '' ;;
      private-addr) echo "172.28.15.1 - - [16/Sep/2026:13:00:00 +0000] \"GET /healthz HTTP/1.1\" 200" ;;
      mapped-addr)  echo "::ffff:172.28.15.10 - - [16/Sep/2026:13:00:00 +0000] \"GET /healthz HTTP/1.1\" 200" ;;
      *)            echo "203.0.113.42 - - [16/Sep/2026:13:00:00 +0000] \"GET /healthz HTTP/1.1\" 200" ;;
    esac
    ;;
  *"HostConfig.NetworkMode"*)
    case "$scenario" in
      edge-bridged) echo "bridge" ;;
      *)            echo "host" ;;
    esac
    ;;
  *"{{.Names}}|{{.Ports}}"*)
    printf 'edge|\nbackend|\ndb-backend|\n'
    case "$scenario" in
      upstream-unpublished) printf 'frontend|18081/tcp\n' ;;
      *)                    printf 'frontend|127.0.0.1:18081->18081/tcp\n' ;;
    esac
    printf 'ingest|127.0.0.1:11262->11262/tcp\nkeycloak|127.0.0.1:18443->18443/tcp, 8080/tcp\n'
    case "$scenario" in
      grafana-world) printf 'grafana|0.0.0.0:3000->3000/tcp\n' ;;
      *)             printf 'grafana|127.0.0.1:3000->3000/tcp\n' ;;
    esac
    printf 'prometheus|[::1]:9090->9090/tcp\n'
    ;;
  *"top edge huser"*)
    case "$scenario" in
      edge-not-running) : ;;
      edge-uid-drift)   printf 'HUSER\n100999\n100999\n' ;;
      *)                printf 'HUSER\n100100\n100100\n100100\n' ;;
    esac
    ;;
  *"nft --json list table inet basetool_edge"*)
    json='{"nftables": [{"table": {"family": "inet", "name": "basetool_edge", "handle": 2}},
{"chain": {"family": "inet", "table": "basetool_edge", "name": "redirect_inbound", "handle": 1, "type": "nat", "hook": "prerouting", "prio": -100, "policy": "accept"}},
{"chain": {"family": "inet", "table": "basetool_edge", "name": "redirect_local", "handle": 2, "type": "nat", "hook": "output", "prio": -100, "policy": "accept"}},
{"chain": {"family": "inet", "table": "basetool_edge", "name": "edge_egress", "handle": 3, "type": "filter", "hook": "output", "prio": 0, "policy": "accept"}},
{"chain": {"family": "inet", "table": "basetool_edge", "name": "edge_only", "handle": 4}},
{"counter": {"family": "inet", "name": "edge_egress_refused", "table": "basetool_edge", "handle": 5, "packets": 0, "bytes": 0}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "redirect_inbound", "handle": 6, "expr": [{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "tcp", "field": "dport"}}, "right": 80}}, {"redirect": {"port": 8080}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "redirect_inbound", "handle": 7, "expr": [{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "tcp", "field": "dport"}}, "right": 443}}, {"redirect": {"port": 8443}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "redirect_inbound", "handle": 8, "expr": [{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "udp", "field": "dport"}}, "right": 443}}, {"redirect": {"port": 8443}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "redirect_local", "handle": 9, "expr": [{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "tcp", "field": "dport"}}, "right": 80}}, {"redirect": {"port": 8080}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "redirect_local", "handle": 10, "expr": [{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "tcp", "field": "dport"}}, "right": 443}}, {"redirect": {"port": 8443}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "redirect_local", "handle": 11, "expr": [{"match": {"op": "==", "left": {"fib": {"result": "type", "flags": ["daddr"]}}, "right": "local"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "udp", "field": "dport"}}, "right": 443}}, {"redirect": {"port": 8443}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_egress", "handle": 12, "expr": [{"match": {"op": "==", "left": {"meta": {"key": "skuid"}}, "right": 100100}}, {"jump": {"target": "edge_only"}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_only", "handle": 13, "expr": [{"match": {"op": "in", "left": {"ct": {"key": "state"}}, "right": ["established", "related"]}}, {"accept": null}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_only", "handle": 14, "expr": [{"match": {"op": "in", "left": {"ct": {"key": "state"}}, "right": "invalid"}}, {"drop": null}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_only", "handle": 17, "expr": [{"match": {"op": "==", "left": {"meta": {"key": "l4proto"}}, "right": {"set": ["tcp", "udp"]}}}, {"match": {"op": "==", "left": {"payload": {"protocol": "th", "field": "sport"}}, "right": {"set": [8080, 8081, 8443]}}}, {"drop": null}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_only", "handle": 19, "expr": [{"match": {"op": "==", "left": {"meta": {"key": "oifname"}}, "right": "lo"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "ip", "field": "daddr"}}, "right": "127.0.0.1"}}, {"match": {"op": "==", "left": {"payload": {"protocol": "tcp", "field": "dport"}}, "right": {"set": [3000, 8081, 11262, 18081, 18443]}}}, {"accept": null}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_only", "handle": 20, "expr": [{"limit": {"rate": 6, "burst": 6, "per": "minute"}}, {"log": {"prefix": "basetool-edge-egress-refused: "}}]}},
{"rule": {"family": "inet", "table": "basetool_edge", "chain": "edge_only", "handle": 21, "expr": [{"counter": "edge_egress_refused"}, {"reject": {"type": "icmpx", "expr": "port-unreachable"}}]}}]}'
    case "$scenario" in
      edge-table-missing) echo MISSING; exit 0 ;;
      edge-no-udp)        edit='s/"protocol": "udp"/"protocol": "tcp"/g' ;;
      edge-extra-port)    edit='s/\[3000, 8081,/[3000, 5432, 8081,/' ;;
      edge-falls-through) edit='s/, {"reject": {"type": "icmpx", "expr": "port-unreachable"}}//' ;;
      edge-open-accept)   edit='s/"handle": 20, "expr": \[/"handle": 20, "expr": [{"accept": null}, /' ;;
      edge-new-accept)    edit='s/\["established", "related"\]/["established", "related", "new"]/' ;;
      *)                  edit='' ;;
    esac
    printf '%s\n' "$json" | sed "$edit"
    ;;
  *"nft list chain inet firewalld filter_INPUT"*)
    printf 'table inet firewalld {\n\tchain filter_INPUT {\n\t\tct state { established, related } accept\n'
    [ "$scenario" = firewalld-strict ] || printf '\t\tct status dnat accept\n'
    printf '\t\tiifname "lo" accept\n\t}\n}\n'
    ;;
  *"cat /etc/fail2ban/jail.local"*)
    printf '[DEFAULT]\n'
    case "$scenario" in
      fail2ban-firewalld-action) printf 'banaction = firewallcmd-rich-rules\nbanaction_allports = firewallcmd-rich-rules\n' ;;
      *)                         printf 'banaction = nftables-multiport\nbanaction_allports = nftables-allports\n' ;;
    esac
    printf '\n[sshd]\nenabled = true\n\n[recidive]\nbanaction = %%(banaction_allports)s\n'
    ;;
  *"rpm -q fail2ban-firewalld"*)
    case "$scenario" in
      fail2ban-firewalld-installed) echo installed ;;
      *)                            echo absent ;;
    esac
    ;;
  *"exec redis-"*"--user admin ping"*)
    redis_cli_without_tls && exit 0
    if [ "${cmd#*exec redis-shared}" = "$cmd" ]; then
      printf 'PONG\nAUTH failed: WRONGPASS invalid username-password pair or user is disabled.\n'
      exit 0
    fi
    case "$scenario" in
      redis-default-on) printf 'PONG\nPONG\n' ;;
      redis-admin-refused)
        printf 'AUTH failed: WRONGPASS invalid username-password pair or user is disabled.\n'
        printf 'AUTH failed: WRONGPASS invalid username-password pair or user is disabled.\n' ;;
      redis-absent)     echo "ABSENT" ;;
      redis-strange)    printf 'PONG\n+SOMETHING ELSE\n' ;;
      *)  printf 'PONG\nAUTH failed: WRONGPASS invalid username-password pair or user is disabled.\n' ;;
    esac
    ;;
  *"exec redis-session"*|*"exec redis-shared"*)
    if redis_cli_without_tls; then
      echo "Error: Connection reset by peer"
      exit 0
    fi
    if [ "${cmd#*exec redis-shared}" = "$cmd" ]; then
      echo "-NOAUTH Authentication required."
      exit 0
    fi
    case "$scenario" in
      redis-open)     echo "+PONG" ;;
      redis-absent)   echo "ABSENT" ;;
      redis-no-reply) echo "NO_REPLY" ;;
      redis-strange)  echo "+SOMETHING ELSE" ;;
      *)              echo "-NOAUTH Authentication required." ;;
    esac
    ;;
  *"exec db-backend sh -c"*"pg_stat_activity"*)
    case "$scenario" in
      db-login-owner) printf 'basetool_backend|false|true\nbasetool_backend_app|false|false\n' ;;
      *) echo "basetool_backend_app|false|false" ;;
    esac
    ;;
  *"exec db-keycloak sh -c"*"pg_stat_activity"*)
    case "$scenario" in
      db-login-superuser) printf 'keycloak_admin|true|true\n' ;;
      db-login-no-session) : ;;
      db-login-absent)
        echo 'Error: no container with name or ID "db-keycloak" found: no such container' >&2
        exit 125 ;;
      *) printf 'basetool_keycloak|false|true\n' ;;
    esac
    ;;
  *"podman inspect acme"*)
    case "$scenario" in
      no-acme) echo "" ;;
      *)       echo "example.test ingest.example.test" ;;
    esac
    ;;
  *"test -r /etc/basetool/basetool.env"*)
    case "$scenario" in
      env-unreadable) echo "" ;;
      *)              echo "yes" ;;
    esac
    ;;
  *"test -e /etc/basetool/basetool.env"*)
    case "$scenario" in
      env-no-env) echo "" ;;
      *)          echo "yes" ;;
    esac
    ;;
  *"test -f /etc/basetool/basetool.env"*)
    case "$scenario" in
      env-no-env) echo "" ;;
      *)          echo "yes" ;;
    esac
    ;;
  *"/etc/basetool/basetool.env"*)
    case "$scenario" in
      env-no-env)     echo "" ;;
      env-unreadable) echo "" ;;
      env-orphan)     printf 'BASETOOL_TRUSTSTORE_HOST_PATH=/etc/basetool/secrets/truststore.p12\n' ;;
      env-dropin)     printf 'BASETOOL_KEYCLOAK_HOST_ALIAS=basetool.example.test:10.0.0.9\n' ;;
      env-retired)    printf 'EDGE_TRUSTED_PROXY=\n' ;;
      traces-on|traces-absent|traces-zero)
                      printf 'MONITORING_TRACING_ENABLED=true\n' ;;
      traces-off)     printf 'MONITORING_TRACING_ENABLED=false\n' ;;
      *)              printf 'POSTGRES_DB=basetool\n' ;;
    esac
    ;;
  *"/*.network"*)
    case "$scenario" in
      pasta-no-alias)
        printf '[Container]\nAddHost=localhost:127.0.0.1\n' ;;
      pasta-ula-alias | pasta-last-wins | pasta-v6-only)
        printf '[Container]\nAddHost=localhost:127.0.0.1\nAddHost=alloy:host-gateway\n'
        printf '[Container]\nAddHost=ingest.example.test:fd00:169:254::2\nAddHost=edge.example.test:fd00:28:15::10\n'
        printf '[Network]\nSubnet=172.28.15.0/24\nSubnet=fd00:28:15::/64\n' ;;
      *)
        printf '[Container]\nAddHost=localhost:127.0.0.1\nAddHost=alloy:host-gateway\n'
        printf '[Container]\nAddHost=ingest.example.test:2001:db8::10\nAddHost=edge.example.test:fd00:28:15::10\n'
        printf '[Network]\nSubnet=172.28.15.0/24\nSubnet=fd00:28:15::/64\n' ;;
    esac
    ;;
  *"ps -eo args="*)
    case "$scenario" in
      pasta-absent)    printf '' ;;
      pasta-v6-only)   echo "/usr/bin/pasta --config-net --map-guest-addr fd00:169:254::2 --quiet" ;;
      pasta-last-wins) echo "/usr/bin/pasta --config-net --map-guest-addr 169.254.1.2 --map-guest-addr fd00:169:254::2 --map-guest-addr fc00::2 --quiet" ;;
      pasta-ula-alias) echo "/usr/bin/pasta --config-net --map-guest-addr 169.254.1.2 --map-guest-addr fd00:169:254::2 --address fc00::3 --gateway fc00::1 --quiet" ;;
      *)               echo "/usr/bin/pasta --config-net --map-guest-addr 169.254.1.2 --map-guest-addr fc00::2 --address fc00::3 --gateway fc00::1 --dns-forward 169.254.1.1 --quiet" ;;
    esac
    ;;
  *".config/containers/systemd"*|*"/etc/containers/systemd/users/"*)
    case "$scenario" in
      env-no-units) echo "" ;;
      env-dropin)   printf '[Container]\nAddHost=basetool.example.test:10.0.0.9\n' ;;
      *)            printf '[Container]\nImage=ghcr.io/example/basetool-backend:stable\nVolume=/etc/basetool/secrets/keystore.p12:/run/secrets/truststore.p12:ro\n' ;;
    esac
    ;;
  *"exec prometheus"*)
    if [ "$scenario" = "no-monitoring" ]; then
      echo 'Error: no such object: "prometheus"' >&2
      exit 125
    fi
    ;;&
  *"ReadonlyRootfs"*)
    for n in edge acme keycloak backend frontend ingest db-backend db-keycloak redis-session redis-shared; do
      ro=true
      case "$scenario" in
        writable-edge)     [ "$n" = edge ] && ro=false ;;
        writable-keycloak) [ "$n" = keycloak ] && ro=false ;;
        ro-container-gone) [ "$n" = redis-shared ] && continue ;;
      esac
      printf '/%s|%s\n' "$n" "$ro"
    done
    ;;
  *"uid_map"*)
    name=db-backend
    case "$cmd" in
      *db-keycloak*) name=db-keycloak ;;
      *redis-session*) name=redis-session ;;
      *redis-shared*) name=redis-shared ;;
    esac
    case "$scenario" in
      container-gone)  [ "$name" = redis-shared ] && { echo ABSENT; exit 0; } ;;
      uid-unreadable)  [ "$name" = redis-shared ] && { echo "Uid:"; exit 0; } ;;
    esac
    case "$scenario" in
      rootless-podman)
        case "$name" in redis-*) host_uid=100998 ;; *) host_uid=100069 ;; esac
        printf 'Uid:\t%s\t%s\t%s\t%s\n' "$host_uid" "$host_uid" "$host_uid" "$host_uid"
        printf 'MAP 0 1000 1\nMAP 1 100000 65536\n'
        ;;
      *)
        case "$name" in redis-*) host_uid=999 ;; *) host_uid=70 ;; esac
        [ "$scenario" = redis-root ] && [ "$name" = redis-shared ] && host_uid=0
        [ "$scenario" = db-wrong-uid ] && [ "$name" = db-backend ] && host_uid=26
        printf 'Uid:\t%s\t%s\t%s\t%s\n' "$host_uid" "$host_uid" "$host_uid" "$host_uid"
        printf 'MAP 0 0 4294967295\n'
        ;;
    esac
    ;;
  *"ps --filter network=net-redis-session"*)
    case "$scenario" in
      session-net-intruder) printf 'redis-session\nfrontend\nredis-session-exporter\ningest\n' ;;
      session-net-empty)    : ;;
      *)                    printf 'redis-session\nfrontend\nredis-session-exporter\n' ;;
    esac
    ;;
  *"ps --format '{{.ImageID}}'"*)
    case "$scenario" in
      no-containers) : ;;
      *) printf '1a2b3c4d5e6f\nabcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789\n1a2b3c4d5e6f\n' ;;
    esac
    ;;
  *"podman_image_info"*)
    case "$scenario" in
      exporter-images-none) emit_prom "" ;;
      exporter-images-stale)
        emit_prom "$(image_info 1a2b3c4d5e6f backend),$(image_info 0f0f0f0f0f0f frontend)" ;;
      *)
        emit_prom "$(image_info 1a2b3c4d5e6f backend),$(image_info abcdef012345 frontend),$(image_info 0f0f0f0f0f0f ingest)" ;;
    esac
    ;;
  *"podman ps -a"*)
    printf 'edge|Up 15 hours (healthy)\nacme|Up 2 days\nkeycloak|Up 15 hours (healthy)\n'
    printf 'backend|Up 9 hours (healthy)\nfrontend|Up 9 hours (healthy)\ningest|Up 9 hours (healthy)\n'
    printf 'db-keycloak|Up 3 days (healthy)\nredis-session|Up 2 days (healthy)\n'
    printf 'redis-shared|Up 2 days (healthy)\n'
    case "$scenario" in
      container-down)      printf 'db-backend|Exited (0) 3 days ago\n' ;;
      container-unhealthy) printf 'db-backend|Up 2 days (unhealthy)\n' ;;
      container-absent)    : ;;
      *)                   printf 'db-backend|Up 2 days (healthy)\n' ;;
    esac
    ;;
  *"https://localhost:9090 up"*)
    case "$scenario" in
      target-down)
        emit_prom "$(sample '"job":"basetool-backend"' 0),$(sample '"job":"basetool-frontend"' 1),$(sample '"job":"basetool-ingest"' 1),$(sample '"job":"keycloak"' 1)" ;;
      target-absent)
        emit_prom "$(sample '"job":"basetool-frontend"' 1),$(sample '"job":"basetool-ingest"' 1),$(sample '"job":"keycloak"' 1)" ;;
      *)
        emit_prom "$(sample '"job":"basetool-backend"' 1),$(sample '"job":"basetool-frontend"' 1),$(sample '"job":"basetool-ingest"' 1),$(sample '"job":"keycloak"' 1)" ;;
    esac
    ;;
  *"count(basetool_container_pids)"*)
    case "$scenario" in
      series-missing) emit_prom "" ;;
      series-empty)   emit_prom "$(sample '' 0)" ;;
      *)              emit_prom "$(sample '' 22)" ;;
    esac
    ;;
  *"count(basetool:container:start_time_seconds)"*)
    case "$scenario" in
      start-time-missing) emit_prom "" ;;
      *)                  emit_prom "$(sample '' 22)" ;;
    esac
    ;;
  *"count(basetool_container_"*)
    emit_prom "$(sample '' 22)"
    ;;
  *"loki_distributor_lines_received_total"*)
    case "$scenario" in
      logs-stopped) emit_prom "$(sample '' 0)" ;;
      logs-absent)  emit_prom "" ;;
      *)            emit_prom "$(sample '' 11.8)" ;;
    esac
    ;;
  *"otelcol_receiver_accepted_spans_total"*)
    case "$scenario" in
      traces-absent) emit_prom "" ;;
      traces-zero)   emit_prom "$(sample '' 0)" ;;
      *)             emit_prom "$(sample '' 4127)" ;;
    esac
    ;;
  *"node_exporter_build_info"*)
    case "$scenario" in
      exporter-drift) emit_prom "$(build_info node_exporter_build_info 1.11.0)" ;;
      exporter-down)  emit_prom "" ;;
      *)              emit_prom "$(build_info node_exporter_build_info "${STUB_NODE_PIN}")" ;;
    esac
    ;;
  *"alloy_build_info"*)
    emit_prom "$(build_info alloy_build_info "v${STUB_ALLOY_PIN}")"
    ;;
  *"/sys/class/net"*)
    echo "IFACE eth0"
    printf '%s = 0\n' net.ipv4.conf.all.accept_redirects net.ipv4.conf.all.secure_redirects \
      net.ipv4.conf.all.send_redirects net.ipv6.conf.all.accept_redirects
    printf '%s = 1\n' net.ipv4.conf.all.rp_filter net.ipv4.conf.all.log_martians
    printf '%s = 0\n' net.ipv4.conf.eth0.accept_redirects net.ipv4.conf.eth0.secure_redirects \
      net.ipv4.conf.eth0.send_redirects
    case "$scenario" in
      iface-redirects) echo "net.ipv6.conf.eth0.accept_redirects = 1" ;;
      *)               echo "net.ipv6.conf.eth0.accept_redirects = 0" ;;
    esac
    ;;
  *"sshd -T -C user=root"*)
    case "$scenario" in
      root-allowed) printf 'permitrootlogin without-password\npasswordauthentication no\n' ;;
      no-allowusers) printf 'permitrootlogin no\npasswordauthentication no\n' ;;
      *) printf 'port 22\npermitrootlogin no\nallowusers greluc\npasswordauthentication no\n' ;;
    esac
    ;;
  *"is-enabled dnf-automatic.timer"*)
    case "$scenario" in updates-disabled) echo "disabled" ;; *) echo "enabled" ;; esac
    ;;
  *"is-active dnf-automatic.timer"*)
    case "$scenario" in updates-disabled) echo "inactive" ;; *) echo "active" ;; esac
    ;;
  *"/etc/dnf/automatic.conf"*)
    runtime='podman podman-* crun conmon netavark aardvark-dns containers-common containers-common-* passt passt-* skopeo'
    case "$scenario" in
      updates-download-only) printf 'upgrade_type = security\napply_updates = no\nexclude = %s\n' "$runtime" ;;
      updates-everything)    printf 'upgrade_type = default\napply_updates = yes\nexclude = %s\n' "$runtime" ;;
      updates-runtime)       printf 'upgrade_type = security\napply_updates = yes\n' ;;
      updates-no-skopeo)     printf 'upgrade_type = security\napply_updates = yes\nexclude = %s\n' "${runtime% skopeo}" ;;
      *)                     printf 'upgrade_type = security\napply_updates = yes\nexclude = %s\n' "$runtime" ;;
    esac
    ;;
  *"python3 -c"*"detect_releasevers"*)
    metalink='https://mirrors.fedoraproject.org/metalink?arch=x86_64&repo'
    case "$scenario" in
      epel-no-minor) printf 'VERSION_ID\t10\n' ;;
      *)             printf 'VERSION_ID\t10.3\n' ;;
    esac
    printf 'REPO\tbaseos\t1\t\thttps://mirrors.rockylinux.org/mirrorlist?arch=x86_64&repo=BaseOS-10\n'
    case "$scenario" in
      epel-stream)  printf 'REPO\tepel\t1\t%s=epel-10s\t\n' "$metalink" ;;
      epel-moving)  printf 'REPO\tepel\t1\t%s=epel-10\t\n' "$metalink" ;;
      epel-absent)  printf 'REPO\tepel\t0\t%s=epel-10.3\t\n' "$metalink" ;;
      epel-baseurl) printf 'REPO\tepel\t1\t\t\thttps://mirror.example.test/pub/epel/10.3/Everything/x86_64/\n' ;;
      *)            printf 'REPO\tepel\t1\t%s=epel-10.3\t\n' "$metalink" ;;
    esac
    printf 'REPO\tepel-testing\t0\t%s=epel-testing-10s\t\n' "$metalink"
    printf 'PKG\tnode-exporter-1.12.1-1.el10_3.x86_64\tepel\n'
    printf 'PKG\tfail2ban-server-1.1.0-6.el10_0.noarch\tepel\n'
    printf 'PKG\tkernel-6.12.0-264.16.1.el10_4.x86_64\tbaseos\n'
    case "$scenario" in
      epel-later-package) printf 'PKG\tprometheus-podman-exporter-2.0.0-1.el10_4.x86_64\tepel\n' ;;
    esac
    ;;
  *)
    echo "hoststub: unhandled command: $cmd" >&2
    exit 1
    ;;
esac
STUB
chmod +x "${WORK}/hoststub.sh"

ALL_LOCAL=(--host frontend=localhost --host ingest=localhost
  --host grafana=localhost)
ALL_IP=(--host frontend=127.0.0.1 --host ingest=127.0.0.1
  --host grafana=127.0.0.1)
MIXED=(--host frontend=localhost --host ingest=localhost
  --host grafana=127.0.0.1)
STUB_ARGS=(--host-stub "bash ${WORK}/hoststub.sh")

assert_status() {
  local label=$1 check=$2 expected=$3 needle=$4
  shift 4
  [ "${1:-}" = "--" ] && shift
  local out parsed got detail
  if [ -n "${ASSERT_STDIN:-}" ]; then
    out="$(printf '%s\n' "$ASSERT_STDIN" | "$PY" "$SUITE" --json --only "$check" "$@" 2>/dev/null)"
  else
    out="$("$PY" "$SUITE" --json --only "$check" "$@" 2>/dev/null)"
  fi
  parsed="$(printf '%s' "$out" | "$PY" -c "
import json,sys
try:
    d=json.loads(sys.stdin.read())
except Exception:
    print('parse-error|no JSON on stdout'); raise SystemExit
print((d[0]['status'] if d else 'none')+'|'+(d[0]['detail'] if d else ''))
")"
  got="${parsed%%|*}"
  detail="${parsed#*|}"

  if [ "$got" != "$expected" ]; then
    bad "$label - expected '$expected', got '$got' (${detail:0:110})"
    return
  fi
  if [ "$needle" != "-" ] && [[ "$detail" != *"$needle"* ]]; then
    bad "$label - status '$got' but for the wrong reason: wanted \"$needle\", got (${detail:0:110})"
    return
  fi
  if [ "$expected" = "fail" ]; then
    RED_COVERED="${RED_COVERED}${check}
"
  fi
  ok "$label"
}

start_fixture() {
  stop_fixture
  "$PY" "${WORK}/fixture.py" --https-port "$HTTPS_PORT" --http-port "$HTTP_PORT" \
    --cert "${WORK}/primary.crt" --key "${WORK}/primary.key" "$@" >"${WORK}/fixture.log" 2>&1 &
  FIXTURE_PID=$!
  for _ in $(seq 1 60); do
    grep -q "fixture: ready" "${WORK}/fixture.log" 2>/dev/null && return 0
    kill -0 "$FIXTURE_PID" 2>/dev/null || {
      say "fixture died:"
      cat "${WORK}/fixture.log"
      return 1
    }
    sleep 0.2
  done
  say "fixture did not become ready"
  cat "${WORK}/fixture.log"
  return 1
}

export BASETOOL_CONFORMANCE_HTTPS_PORT="$HTTPS_PORT"
export BASETOOL_CONFORMANCE_HTTP_PORT="$HTTP_PORT"
export BASETOOL_CONFORMANCE_CA_BUNDLE="${WORK}/bundle.pem"

say ""
say "== the suite is wired correctly =="
if "$PY" "$SUITE" --list >/dev/null 2>&1; then ok "--list runs"; else bad "--list runs"; fi

if "$PY" - <<'WILDCARD' >/dev/null 2>&1
import importlib.util, sys
spec = importlib.util.spec_from_file_location("cc", "scripts/check-conformance.py")
cc = importlib.util.module_from_spec(spec); sys.modules["cc"] = cc; spec.loader.exec_module(cc)
cases = [
    ("api.example.com",   ["*.example.com"], True),
    ("example.com",       ["*.example.com"], False),
    ("a.b.example.com",   ["*.example.com"], False),
    ("API.Example.COM",   ["*.example.com"], True),
    ("example.com.",      ["example.com"],   True),
    ("evil.com",          ["*.example.com"], False),
    ("example.com",       ["example.com", "api.example.com"], True),
]
sys.exit(0 if all(cc._san_covers(h, s) is e for h, s, e in cases) else 1)
WILDCARD
then
  ok "a wildcard SAN covers one label, and only one"
else
  bad "a wildcard SAN covers one label, and only one"
fi
if "$PY" "$SUITE" --only no-such-check >/dev/null 2>&1; then
  bad "an unknown --only is rejected"
else
  ok "an unknown --only is rejected"
fi
if "$PY" "$SUITE" --host bogus >/dev/null 2>&1; then
  bad "a malformed --host is rejected"
else
  ok "a malformed --host is rejected"
fi
if "$PY" "$SUITE" --json --only container-metrics 2>/dev/null | grep -q '"status": "skip"'; then
  ok "a host check skips rather than fails without host access"
else
  bad "a host check skips rather than fails without host access"
fi
SEAM_OUT="$("$PY" "$SUITE" --only vhost-reachable "${ALL_LOCAL[@]}" 2>/dev/null || true)"
if printf '%s' "$SEAM_OUT" | grep -q "test seams active"; then
  ok "the report says when a test seam is active"
else
  bad "the report says when a test seam is active"
fi

say ""
say "== external checks go GREEN against a correct fixture =="
export STUB_SCENARIO=healthy
start_fixture || exit 2
assert_status "vhost-reachable passes" vhost-reachable pass - -- "${ALL_LOCAL[@]}"
assert_status "certificate-valid passes" certificate-valid pass - -- "${ALL_LOCAL[@]}"
assert_status "certificate-shared passes" certificate-shared pass - \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
assert_status "http-redirects passes" http-redirects pass - -- "${ALL_LOCAL[@]}"
assert_status "ipv6-reachable passes" ipv6-reachable pass - -- "${ALL_LOCAL[@]}"

say ""
say "== external checks go RED when the target is broken =="
stop_fixture
assert_status "vhost-reachable fails when nothing listens" \
  vhost-reachable fail "unreachable" -- "${ALL_LOCAL[@]}"

start_fixture --status-root 503 || exit 2
assert_status "vhost-reachable fails on a 5xx upstream" \
  vhost-reachable fail "answered 503" -- "${ALL_LOCAL[@]}"

start_fixture --cert "${WORK}/expiring.crt" --key "${WORK}/expiring.key" || exit 2
assert_status "certificate-valid fails inside the renewal margin" \
  certificate-valid fail "expires in" -- "${ALL_LOCAL[@]}"

start_fixture || exit 2
assert_status "certificate-valid fails when the SAN does not cover the name" \
  certificate-valid fail "not covered by SAN list" -- "${ALL_IP[@]}"

start_fixture --sni-cert "${WORK}/secondary.crt" --sni-key "${WORK}/secondary.key" || exit 2
assert_status "certificate-shared fails on two distinct leaves" \
  certificate-shared fail "distinct leaf certificates" -- "${STUB_ARGS[@]}" "${MIXED[@]}"
STUB_SCENARIO=no-acme assert_status \
  "certificate-shared skips where the host issues no certificates of its own" \
  certificate-shared skip "ACME_HOSTS is empty" -- "${STUB_ARGS[@]}" "${MIXED[@]}"

start_fixture --http-status 200 || exit 2
assert_status "http-redirects fails when :80 serves content" \
  http-redirects fail "did not redirect" -- "${ALL_LOCAL[@]}"

start_fixture --no-v6 || exit 2
assert_status "ipv6-reachable fails when the target has no v6 listener" \
  ipv6-reachable fail "unreachable" -- "${ALL_LOCAL[@]}"

start_fixture || exit 2
assert_status "rate-limit-active fails when nothing is ever refused" \
  rate-limit-active fail "drew no 429" -- --include-load "${ALL_LOCAL[@]}"
assert_status "rate-limit-active skips without --include-load" \
  rate-limit-active skip "opt-in" -- "${ALL_LOCAL[@]}"

say ""
say "== the Redis probes speak the TLS client flags of the units' own health check =="
REDIS_UNITS=("${HERE}/../quadlet/systemd/redis-session.container" "${HERE}/../quadlet/systemd/redis-shared.container")
STUB_REDIS_TLS_FLAGS="$(sed -n 's/^HealthCmd=redis-cli \(--tls .*\) ping .*/\1/p' "${REDIS_UNITS[0]}")"
if [ -n "$STUB_REDIS_TLS_FLAGS" ] \
  && [ "$(sed -n 's/^HealthCmd=redis-cli \(--tls .*\) ping .*/\1/p' "${REDIS_UNITS[1]}")" = "$STUB_REDIS_TLS_FLAGS" ]; then
  ok "both Redis units probe themselves with: ${STUB_REDIS_TLS_FLAGS}"
else
  bad "the Redis units' HealthCmd lines carry no common TLS client flags to probe with"
fi
export STUB_REDIS_TLS_FLAGS

say ""
say "== host checks go GREEN against a healthy stub =="
export STUB_SCENARIO=healthy
assert_status "client-address-visible passes" client-address-visible pass "203.0.113.42" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
assert_status "containers-running passes" containers-running pass "up and healthy" -- "${STUB_ARGS[@]}"
assert_status "containers-unprivileged passes" containers-unprivileged pass "redis-shared=999" -- "${STUB_ARGS[@]}"
assert_status "containers-read-only passes" containers-read-only pass "all 10 app containers" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=rootless-podman assert_status "containers-unprivileged passes through a rootless uid_map" containers-unprivileged pass "db-backend=70" -- "${STUB_ARGS[@]}"
assert_status "redis-requires-auth passes" redis-requires-auth pass "NOAUTH" -- "${STUB_ARGS[@]}"
assert_status "redis-default-user-off passes" redis-default-user-off pass "default off" -- "${STUB_ARGS[@]}"
assert_status "redis-session-isolated passes" redis-session-isolated pass "redis-session-exporter" -- "${STUB_ARGS[@]}"
assert_status "database-logins-unprivileged passes, with keycloak on its owner role" database-logins-unprivileged pass \
  "backend as basetool_backend_app; keycloak as basetool_keycloak" -- "${STUB_ARGS[@]}"
assert_status "scrape-targets-up passes" scrape-targets-up pass "targets up" -- "${STUB_ARGS[@]}"
assert_status "container-metrics passes" container-metrics pass "populated" -- "${STUB_ARGS[@]}"
: >"${WORK}/prom-argv.log"
STUB_ARGV_LOG="${WORK}/prom-argv.log" ASSERT_STDIN=stub-sudo-pw assert_status \
  "container-metrics passes through --sudo, the quoted query intact" \
  container-metrics pass "populated" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
if grep -q "exec prometheus promtool query instant -o json --http.config.file=/etc/prometheus/promtool-http.yml https://localhost:9090 " "${WORK}/prom-argv.log"; then
  ok "PromQL runs through promtool over mutual TLS inside the prometheus container"
else
  bad "PromQL command lines: $(tr '\n' '|' <"${WORK}/prom-argv.log" | cut -c1-240)"
fi
assert_status "log-streams passes" log-streams pass "ingesting" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=traces-on assert_status \
  "trace-pipeline passes when spans are arriving" trace-pipeline pass "accepted" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=traces-off assert_status \
  "trace-pipeline skips when tracing is switched off" trace-pipeline skip "emit no spans" \
  -- "${STUB_ARGS[@]}"

say ""
say "== host checks go RED when the host is broken =="
STUB_SCENARIO=private-addr assert_status \
  "client-address-visible fails on a private/bridge client address" \
  client-address-visible fail "private/bridge address" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
STUB_SCENARIO=mapped-addr assert_status \
  "client-address-visible fails on the IPv4-MAPPED form of a bridge address" \
  client-address-visible fail "private/bridge address" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
STUB_SCENARIO=single-bucket assert_status \
  "client-address-visible fails when the edge sees one distinct client" \
  client-address-visible fail "distinct client address" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
STUB_RUNTIME=podman STUB_SCENARIO=private-addr assert_status \
  "client-address-visible reads the log under podman too" \
  client-address-visible fail "private/bridge address" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
STUB_RUNTIME=podman STUB_LOG_DRIVER=k8s-file STUB_SCENARIO=private-addr assert_status \
  "client-address-visible reads the log under podman k8s-file too" \
  client-address-visible fail "private/bridge address" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"
STUB_SCENARIO=no-log-line assert_status \
  "client-address-visible fails when the probe never reached the log" \
  client-address-visible fail "probe marker" \
  -- "${STUB_ARGS[@]}" "${ALL_LOCAL[@]}"

STUB_SCENARIO=container-down assert_status \
  "containers-running fails on an exited container" \
  containers-running fail "Exited" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=container-unhealthy assert_status \
  "containers-running fails on an unhealthy container" \
  containers-running fail "unhealthy" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=redis-root assert_status "containers-unprivileged fails when redis runs as root inside the container" containers-unprivileged fail "running as ROOT" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=db-wrong-uid assert_status "containers-unprivileged fails on a uid that is neither root nor the expected one" containers-unprivileged fail "expected 70" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=uid-unreadable assert_status "containers-unprivileged fails rather than passes when the uid cannot be read" containers-unprivileged fail "could not read" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=container-gone assert_status "containers-unprivileged fails when the container is not running at all" containers-unprivileged fail "not running" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=writable-edge assert_status "containers-read-only fails on a writable root filesystem" containers-read-only fail "writable root filesystem" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=writable-keycloak assert_status "containers-read-only fails on keycloak, which needed a tmpfs to get there" containers-read-only fail "writable root filesystem" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=ro-container-gone assert_status "containers-read-only fails when a container is absent rather than passing it over" containers-read-only fail "says nothing" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=container-absent assert_status \
  "containers-running fails on a missing container" \
  containers-running fail "is absent" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=redis-open assert_status \
  "redis-requires-auth fails when an unauthenticated ping is answered" \
  redis-requires-auth fail "UNAUTHENTICATED ping" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=redis-absent assert_status \
  "redis-requires-auth fails when there is no redis container" \
  redis-requires-auth fail "no running redis" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=redis-no-reply assert_status \
  "redis-requires-auth fails when the probe cannot complete" \
  redis-requires-auth fail "says nothing about" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=redis-strange assert_status \
  "redis-requires-auth fails on an answer that is neither" \
  redis-requires-auth fail "neither the healthy answer" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=redis-default-on assert_status \
  "redis-default-user-off fails when a password-only AUTH is answered" \
  redis-default-user-off fail "PONG to a password-only AUTH" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=redis-admin-refused assert_status \
  "redis-default-user-off fails rather than passes when admin itself is refused" \
  redis-default-user-off fail "proves nothing" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=redis-absent assert_status \
  "redis-default-user-off fails when there is no redis container" \
  redis-default-user-off fail "no running redis" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=redis-strange assert_status \
  "redis-default-user-off fails on an answer that is neither" \
  redis-default-user-off fail "neither the healthy answer" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=session-net-intruder assert_status \
  "redis-session-isolated fails when another container joins the session network" \
  redis-session-isolated fail "ingest on net-redis-session" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=session-net-empty assert_status \
  "redis-session-isolated fails rather than passes when the filter sees nothing" \
  redis-session-isolated fail "says nothing" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=db-login-superuser assert_status \
  "database-logins-unprivileged fails when keycloak logs in as a superuser" \
  database-logins-unprivileged fail "keycloak logs in to db-keycloak as the superuser keycloak_admin" \
  -- "${STUB_ARGS[@]}"
STUB_SCENARIO=db-login-no-session assert_status \
  "database-logins-unprivileged fails rather than passes when no JDBC session is there to read" \
  database-logins-unprivileged fail "says nothing about the role keycloak logs in as" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=db-login-absent assert_status \
  "database-logins-unprivileged fails when the database container is not there" \
  database-logins-unprivileged fail "no such container" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=db-login-owner assert_status \
  "database-logins-unprivileged fails when the backend logs in as the role that owns its schema" \
  database-logins-unprivileged fail "backend logs in to db-backend as basetool_backend, which owns its schema" \
  -- "${STUB_ARGS[@]}"

STUB_SCENARIO=target-down assert_status \
  "scrape-targets-up fails on up=0" scrape-targets-up fail "up=0" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=target-absent assert_status \
  "scrape-targets-up fails on a target Prometheus does not know" \
  scrape-targets-up fail "absent from Prometheus" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=series-missing assert_status \
  "container-metrics fails on an absent series" \
  container-metrics fail "basetool_container_pids" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=series-empty assert_status \
  "container-metrics fails on a series with no samples" \
  container-metrics fail "basetool_container_pids" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=start-time-missing assert_status \
  "container-metrics fails when the restart-loop alert's start-time series is absent" \
  container-metrics fail "basetool:container:start_time_seconds" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=logs-stopped assert_status \
  "log-streams fails when ingestion has stopped" log-streams fail "has stopped" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=logs-absent assert_status \
  "log-streams fails when the metric is absent" log-streams fail "no samples" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=traces-absent assert_status \
  "trace-pipeline fails when no span has ever arrived" \
  trace-pipeline fail "no samples at all" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=traces-zero assert_status \
  "trace-pipeline fails when the receiver has accepted zero" \
  trace-pipeline fail "accepted 0 spans" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "edge-host-network passes when the edge is on the host network and every publish is on loopback" \
  edge-host-network pass "frontend on 127.0.0.1:18081, ingest on 127.0.0.1:11262" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=edge-bridged assert_status \
  "edge-host-network fails when the edge runs in a container network" \
  edge-host-network fail "network mode 'bridge'" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=upstream-unpublished assert_status \
  "edge-host-network fails when an upstream only exposes its port" \
  edge-host-network fail "frontend does not publish 127.0.0.1:18081" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=grafana-world assert_status \
  "edge-host-network fails when a container publishes on a routable address" \
  edge-host-network fail "grafana publishes on a routable address: 0.0.0.0:3000" -- "${STUB_ARGS[@]}"

ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=healthy assert_status \
  "edge-firewall passes on the table the role loads" \
  edge-firewall pass "80/tcp -> 8080, 443/tcp -> 8443, 443/udp -> 8443 in both directions; uid 100100" \
  -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-table-missing assert_status \
  "edge-firewall fails when the kernel holds no table" \
  edge-firewall fail "holds no inet basetool_edge table" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-no-udp assert_status \
  "edge-firewall fails when HTTP/3's UDP 443 is not redirected" \
  edge-firewall fail "redirect_inbound redirects 80/tcp -> 8080, 443/tcp -> 8443, not" \
  -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-uid-drift assert_status \
  "edge-firewall fails when the limited uid is not the one the edge runs as" \
  edge-firewall fail "limits the sockets of uid [100100], but the edge runs as host uid [100999]" \
  -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-not-running assert_status \
  "edge-firewall fails rather than passing when no edge process runs" \
  edge-firewall fail "no edge process runs" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-extra-port assert_status \
  "edge-firewall fails when the edge may reach a port beyond its upstreams" \
  edge-firewall fail "admits loopback ports [3000, 5432, 8081, 11262, 18081, 18443]" \
  -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-open-accept assert_status \
  "edge-firewall fails on a further accepting rule in edge_only" \
  edge-firewall fail "holds 1 further accepting rule" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-new-accept assert_status \
  "edge-firewall fails when the conntrack rule also admits new connections" \
  edge-firewall fail "holds 1 further accepting rule" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=edge-falls-through assert_status \
  "edge-firewall fails when edge_only does not end in its reject" \
  edge-firewall fail "does not end in its counted reject" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=firewalld-strict assert_status \
  "edge-firewall fails when firewalld would refuse the redirected traffic" \
  edge-firewall fail "StrictForwardPorts must stay off" -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
STUB_SCENARIO=healthy assert_status \
  "edge-firewall skips without --sudo" \
  edge-firewall skip "pass --sudo" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "fail2ban-bans-through-nftables passes on the jail the role writes" \
  fail2ban-bans-through-nftables pass "bans through nftables-multiport and nftables-allports" \
  -- "${STUB_ARGS[@]}"
STUB_SCENARIO=fail2ban-firewalld-action assert_status \
  "fail2ban-bans-through-nftables fails on firewalld rich rules, which the redirect bypasses" \
  fail2ban-bans-through-nftables fail "banaction is 'firewallcmd-rich-rules', not 'nftables-multiport'" \
  -- "${STUB_ARGS[@]}"
STUB_SCENARIO=fail2ban-firewalld-installed assert_status \
  "fail2ban-bans-through-nftables fails while fail2ban-firewalld is installed" \
  fail2ban-bans-through-nftables fail "fail2ban-firewalld is installed" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=no-monitoring assert_status \
  "container-metrics fails clearly when the host has no monitoring plane" \
  container-metrics fail "no monitoring plane" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=env-orphan assert_status \
  "env-reaches-the-units fails when the .env sets a baked variable the units ignore" \
  env-reaches-the-units fail "has no effect" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=env-retired assert_status \
  "env-reaches-the-units fails when the .env still sets a variable nothing reads, even empty" \
  env-reaches-the-units fail "EDGE_TRUSTED_PROXY is set in .env but nothing reads it any more" \
  -- "${STUB_ARGS[@]}"
STUB_SCENARIO=env-dropin assert_status \
  "env-reaches-the-units passes when a drop-in carries the override" \
  env-reaches-the-units pass "reach the units" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=env-no-env assert_status \
  "env-reaches-the-units skips when the host has no .env" \
  env-reaches-the-units skip "no /etc/basetool/basetool.env" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=env-no-units assert_status \
  "env-reaches-the-units skips when the host has no Quadlet units anywhere" \
  env-reaches-the-units skip "no Quadlet units found" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=env-unreadable assert_status \
  "env-reaches-the-units says so when it cannot READ the .env, not that it is empty" \
  env-reaches-the-units skip "not readable by this SSH account" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=healthy assert_status \
  "env-reaches-the-units passes when no per-host override is set at all" \
  env-reaches-the-units pass "uncontested" -- "${STUB_ARGS[@]}"

pins="$(
  "$PY" - "$SUITE" <<'PYEOF'
import importlib.util, sys
spec = importlib.util.spec_from_file_location("cc", sys.argv[1])
m = importlib.util.module_from_spec(spec)
sys.modules["cc"] = m
spec.loader.exec_module(m)
print(m._compose_pinned_version("node-exporter") or "", m._compose_pinned_version("alloy") or "")
PYEOF
)"
read -r STUB_NODE_PIN STUB_ALLOY_PIN <<<"$pins"
export STUB_NODE_PIN STUB_ALLOY_PIN
if [[ "$STUB_NODE_PIN" =~ ^[0-9]+\.[0-9]+ && "$STUB_ALLOY_PIN" =~ ^[0-9]+\.[0-9]+ ]]; then
  ok "the compose pins are readable without a YAML parser (node-exporter ${STUB_NODE_PIN}, alloy ${STUB_ALLOY_PIN})"
else
  bad "the compose pins could not be read: '${pins}'"
fi
STUB_SCENARIO=healthy assert_status \
  "host-exporter-versions passes when both host packages run the pinned version" \
  host-exporter-versions pass "match the compose pins" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=exporter-drift assert_status \
  "host-exporter-versions fails when the host package drifted from the pin" \
  host-exporter-versions fail "runs 1.11.0, the compose pin is" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=exporter-down assert_status \
  "host-exporter-versions fails, rather than passes, when the version cannot be read" \
  host-exporter-versions fail "Prometheus holds no node_exporter_build_info" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "podman-exporter-images-current passes when every image in use is exported, a full id shortened" \
  podman-exporter-images-current pass "reports all 2 image(s) in use" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=exporter-images-stale assert_status \
  "podman-exporter-images-current fails when the exporter misses an image a container runs" \
  podman-exporter-images-current fail "1 of 2 image(s) in use are not in the exporter's image list: abcdef012345" \
  -- "${STUB_ARGS[@]}"
STUB_SCENARIO=exporter-images-none assert_status \
  "podman-exporter-images-current fails, rather than passes, when the exporter reports no image" \
  podman-exporter-images-current fail "reports no images" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=no-containers assert_status \
  "podman-exporter-images-current skips when no container runs" \
  podman-exporter-images-current skip "no container runs" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "security-updates-enabled passes on an enabled, security-only, runtime-excluding setup" \
  security-updates-enabled pass "security-only" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=updates-disabled assert_status \
  "security-updates-enabled fails when the timer is installed and not running" \
  security-updates-enabled fail "no security updates" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=updates-download-only assert_status \
  "security-updates-enabled fails when updates are downloaded and never applied" \
  security-updates-enabled fail "never installed" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=updates-everything assert_status \
  "security-updates-enabled fails on unattended feature updates" \
  security-updates-enabled fail "expected security" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=updates-runtime assert_status \
  "security-updates-enabled fails when the container runtime is not excluded" \
  security-updates-enabled fail "runtime is not excluded" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=updates-no-skopeo assert_status \
  "security-updates-enabled fails when skopeo moves unattended while the rest of the runtime is held" \
  security-updates-enabled fail "(skopeo)" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "epel-branch passes when EPEL resolves to the host's minor and a later base package is not counted" \
  epel-branch pass "EPEL resolves to 10.3, the host's own minor (epel)" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=epel-baseurl assert_status \
  "epel-branch reads the branch out of a base URL too" \
  epel-branch pass "EPEL resolves to 10.3" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=epel-stream assert_status \
  "epel-branch fails when EPEL resolves to the CentOS Stream branch" \
  epel-branch fail "epel resolves to EPEL 10s, the host is 10.3" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=epel-moving assert_status \
  "epel-branch fails when EPEL resolves to the moving epel-10 alias" \
  epel-branch fail "epel resolves to EPEL 10, the host is 10.3" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=epel-later-package assert_status \
  "epel-branch fails when a package from a later EPEL branch is installed" \
  epel-branch fail "prometheus-podman-exporter-2.0.0-1.el10_4.x86_64" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=epel-absent assert_status \
  "epel-branch fails, rather than passes, when no EPEL repository is enabled" \
  epel-branch fail "no enabled EPEL repository" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=epel-no-minor assert_status \
  "epel-branch fails when the host's release names no minor" \
  epel-branch fail "which names no minor" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "pasta-maps-host-aliases passes under Podman 6 with host-gateway mapped and the v6 alias on the host's own address" \
  pasta-maps-host-aliases pass "every host-alias address (169.254.1.2)" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=pasta-ula-alias assert_status \
  "pasta-maps-host-aliases fails a v6 ULA alias that Podman 6's --address redirects away from the host" \
  pasta-maps-host-aliases fail "alias names to fd00:169:254::2" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=pasta-last-wins assert_status \
  "pasta-maps-host-aliases fails a v6 mapping that a later --map-guest-addr of the same version replaced" \
  pasta-maps-host-aliases fail "alias names to fd00:169:254::2" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=pasta-v6-only assert_status \
  "pasta-maps-host-aliases fails when a v6-only mapping replaced podman's host-gateway one" \
  pasta-maps-host-aliases fail "alias names to 169.254.1.2" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=pasta-absent assert_status \
  "pasta-maps-host-aliases skips when no rootless network runs" \
  pasta-maps-host-aliases skip "no pasta process runs" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=pasta-no-alias assert_status \
  "pasta-maps-host-aliases skips when no unit aliases a host-mapped address" \
  pasta-maps-host-aliases skip "no Quadlet unit aliases" -- "${STUB_ARGS[@]}"

STUB_SCENARIO=healthy assert_status \
  "ssh-root-login-refused passes when root is refused and AllowUsers names the admin" \
  ssh-root-login-refused pass "allowusers greluc" -- "${STUB_ARGS[@]}"
: >"${WORK}/stub-argv.log"
STUB_ARGV_LOG="${WORK}/stub-argv.log" ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=healthy assert_status \
  "ssh-root-login-refused passes through --sudo, the password on stdin" \
  ssh-root-login-refused pass "allowusers greluc" \
  -- --sudo --sudo-password-stdin "${STUB_ARGS[@]}"
if grep -q "sudo -k -S -p '' bash -c 'cd /; c=" "${WORK}/stub-argv.log" \
  && ! grep -q "stub-sudo-pw" "${WORK}/stub-argv.log"; then
  ok "--sudo wraps the command in sudo -k -S and never puts the password on a command line"
else
  bad "--sudo command lines: $(tr '\n' '|' <"${WORK}/stub-argv.log" | cut -c1-200)"
fi
sudo_out="$(printf 'wrong-pw\n' | "$PY" "$SUITE" --json --only ssh-root-login-refused \
  --sudo --sudo-password-stdin "${STUB_ARGS[@]}" 2>&1)"
sudo_rc=$?
if [ "$sudo_rc" -ne 0 ] && [[ "$sudo_out" == *"did not accept the password, no check was run"* ]] \
  && [[ "$sudo_out" != *'"status"'* ]]; then
  ok "--sudo stops before any check when sudo refuses the password"
else
  bad "--sudo with a wrong password - rc=$sudo_rc: ${sudo_out:0:160}"
fi
STUB_SCENARIO=root-allowed assert_status \
  "ssh-root-login-refused fails when root may log in by key" \
  ssh-root-login-refused fail "permitrootlogin is without-password" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=healthy assert_status \
  "network-sysctls passes when redirects are refused and sources filtered" \
  network-sysctls pass "all 10 redirect and source-filter values" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=iface-redirects assert_status \
  "network-sysctls fails when one interface still accepts IPv6 redirects" \
  network-sysctls fail "net.ipv6.conf.eth0.accept_redirects is 1" -- "${STUB_ARGS[@]}"
STUB_SCENARIO=no-allowusers assert_status \
  "ssh-root-login-refused fails without an AllowUsers list" \
  ssh-root-login-refused fail "no AllowUsers" -- "${STUB_ARGS[@]}"

SUDO_ARGS=(--sudo --sudo-password-stdin "${STUB_ARGS[@]}")
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=healthy assert_status \
  "internal-ca-key-absent passes when no key under /etc/basetool is a CA's" \
  internal-ca-key-absent pass "none of the 1 private keys under /etc/basetool is the key of one of 2 CA certificates" \
  -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=ca-key-on-host assert_status \
  "internal-ca-key-absent fails on a CA key, whatever the file is called" \
  internal-ca-key-absent fail "looks harmless.pem: the private key of the internal CA" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=ca-key-encrypted assert_status \
  "internal-ca-key-absent fails on a key it cannot read, which could be the CA's" \
  internal-ca-key-absent fail "enc.key: an encrypted or unreadable private key" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=no-ca-cert assert_status \
  "internal-ca-key-absent fails rather than passing when it finds no CA certificate to compare" \
  internal-ca-key-absent fail "no CA certificate under /etc/basetool" -- "${SUDO_ARGS[@]}"
STUB_SCENARIO=healthy assert_status \
  "internal-ca-key-absent skips without --sudo, which the TLS material needs" \
  internal-ca-key-absent skip "pass --sudo" -- "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=healthy assert_status \
  "internal-tls-file-modes passes when every key is its holder's alone" \
  internal-tls-file-modes pass "5 files in /etc/basetool/secrets/tls, 2 of them key material" \
  -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=tls-key-readable assert_status \
  "internal-tls-file-modes fails on a PEM key everyone can read" \
  internal-tls-file-modes fail "db-backend.key: mode 0644 exposes a private key" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=tls-key-root assert_status \
  "internal-tls-file-modes fails on a PEM key of host root, which PostgreSQL refuses" \
  internal-tls-file-modes fail "db-backend.key: owned by uid 0, not by the service user 1000" \
  -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=tls-store-written assert_status \
  "internal-tls-file-modes fails on a keystore its group can write" \
  internal-tls-file-modes fail "backend.p12: mode 0660 exposes a private key" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=tls-trust-written assert_status \
  "internal-tls-file-modes fails on a trust anchor others can rewrite" \
  internal-tls-file-modes fail "ca-bundle.crt: mode 0666 lets others than its owner write it" \
  -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=tls-dir-missing assert_status \
  "internal-tls-file-modes fails rather than passing when the material is missing" \
  internal-tls-file-modes fail "no internal TLS material in /etc/basetool/secrets/tls" \
  -- "${SUDO_ARGS[@]}"
STUB_SCENARIO=healthy assert_status \
  "internal-tls-file-modes skips without --sudo" \
  internal-tls-file-modes skip "pass --sudo" -- "${STUB_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=healthy assert_status \
  "prometheus-web-tls passes when the secret opens with the release's TLS half" \
  prometheus-web-tls pass "prometheus-web.yml opens with the release's" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=web-tls-differs assert_status \
  "prometheus-web-tls fails when the secret's TLS half is not the release's" \
  prometheus-web-tls fail "re-assemble it" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=web-no-auth assert_status \
  "prometheus-web-tls fails when the secret drops the basic-auth user" \
  prometheus-web-tls fail "names no basic_auth_users" -- "${SUDO_ARGS[@]}"
ASSERT_STDIN=stub-sudo-pw STUB_SCENARIO=web-missing assert_status \
  "prometheus-web-tls fails rather than passing when a file is missing" \
  prometheus-web-tls fail "is missing" -- "${SUDO_ARGS[@]}"
STUB_SCENARIO=healthy assert_status \
  "prometheus-web-tls skips without --sudo" \
  prometheus-web-tls skip "pass --sudo" -- "${STUB_ARGS[@]}"

say ""
say "== the client-address classifier, on the spellings a scenario cannot reach =="
classifier_result="$(
  "$PY" - "$SUITE" <<'PYEOF'
import importlib.util
import sys

spec = importlib.util.spec_from_file_location("cc", sys.argv[1])
module = importlib.util.module_from_spec(spec)
sys.modules["cc"] = module          # dataclasses resolves a class's module by name
spec.loader.exec_module(module)

CASES = [
    ("::ffff:172.28.15.10", True,  "the IPv4-mapped bridge address (finding 1)"),
    ("::ffff:10.9.0.14",    True,  "the mapped shape this deployment measured"),
    ("172.28.15.1",         True,  "the same address written bare"),
    ("172.2.3.4",           False, "public, but the old '172.2' prefix called it private"),
    ("172.31.255.254",      True,  "the top of RFC 1918's 172.16/12"),
    ("172.32.0.1",          False, "one address outside it"),
    ("203.0.113.42",        False, "TEST-NET-3, which the fixtures use as a public client"),
    ("127.0.0.1",           True,  "loopback"),
    ("::1",                 True,  "loopback, v6"),
    ("fd00::1",             True,  "RFC 4193 unique-local"),
    ("fe80::1%eth0",        True,  "link-local carrying a zone id"),
    ("2026/09/17",          True,  "not an address at all -- an nginx [notice] line"),
    ("8.8.8.8",             False, "plainly public"),
]
for text, want, why in CASES:
    got = module._is_private(text)
    print(f"{'ok' if got == want else 'FAIL'}|{text}|{got}|{why}")
PYEOF
)"
while IFS='|' read -r verdict text got why; do
  [[ -n "$verdict" ]] || continue
  if [[ "$verdict" == "ok" ]]; then
    ok "_is_private(${text}) = ${got} -- ${why}"
  else
    bad "_is_private(${text}) = ${got} -- ${why}"
  fi
done <<<"$classifier_result"

say ""
say "== every value the generator bakes into the units is one env-reaches-units watches =="
parity_result="$(
  "$PY" - "$SUITE" "${HERE}/generate-quadlet.py" <<'PYEOF'
import importlib.util
import sys


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


suite = load("cc_parity", sys.argv[1])
generator = load("gq_parity", sys.argv[2])
for var in sorted({**generator.PATH_VARS, **generator.VALUE_VARS}):
    print(f"{'ok' if var in suite.BAKED_INTO_UNITS else 'FAIL'}|{var}")
PYEOF
)"
while IFS='|' read -r verdict var; do
  [[ -n "$verdict" ]] || continue
  if [[ "$verdict" == "ok" ]]; then
    ok "BAKED_INTO_UNITS watches ${var}"
  else
    bad "BAKED_INTO_UNITS misses ${var}, which generate-quadlet.py bakes into the units"
  fi
done <<<"$parity_result"

say ""
say "== every registered check has a red scenario that actually behaved =="
REGISTERED="$("$PY" "$SUITE" --list | awk '{print $1}' | sort -u)"
COVERED="$(printf '%s' "$RED_COVERED" | grep -v '^$' | sort -u)"
MISSING="$(comm -23 <(printf '%s\n' "$REGISTERED") <(printf '%s\n' "$COVERED"))"
if [ -z "$MISSING" ]; then
  ok "all $(printf '%s\n' "$REGISTERED" | wc -l | tr -d ' ') checks have a demonstrated red scenario"
else
  bad "no demonstrated red scenario for: $(printf '%s' "$MISSING" | tr '\n' ' ')"
fi

say ""
say "== a connection failure carries its errno =="
errno_probe="$(
  "$PY" - "$SUITE" <<'PYEOF'
import importlib.util, socket, sys

spec = importlib.util.spec_from_file_location("conf", sys.argv[1])
m = importlib.util.module_from_spec(spec)
sys.modules["conf"] = m
spec.loader.exec_module(m)

sock = socket.socket()
sock.bind(("127.0.0.1", 0))
free_port = sock.getsockname()[1]
sock.close()

try:
    m._connect("127.0.0.1", free_port, socket.AF_INET, 5)
except OSError as exc:
    print("errno=%r" % (exc.errno,))
else:
    print("errno=CONNECTED-UNEXPECTEDLY")
PYEOF
)"
case "$errno_probe" in
  errno=None | errno=CONNECTED-UNEXPECTEDLY)
    bad "_connect lost the errno ($errno_probe) - the ipv6-reachable skip path is dead again"
    ;;
  errno=*)
    ok "_connect preserves the errno ($errno_probe)"
    ;;
  *)
    bad "the errno probe produced nothing usable: $errno_probe"
    ;;
esac

say ""
say "-------------------------------------------------------------"
say "${PASSED} passed, ${FAILED} failed"
[ "$FAILED" -eq 0 ] || exit 1
