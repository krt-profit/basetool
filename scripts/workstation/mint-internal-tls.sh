#!/bin/sh

set -eu
umask 077

usage() {
  cat >&2 <<'EOT'
USAGE
  TLS_STORE_PASSWORD=... mint-internal-tls.sh --work TMPFS --out DIR \
      --service backend=dns:backend,dns:localhost,ip:127.0.0.1 \
      --service frontend=dns:frontend,dns:localhost,ip:127.0.0.1 [...] \
      [--pem-service db-backend=dns:db-backend [...]] \
      [--pem-client db-backend-app=ROLE [...]] \
      [--days 365] [--prefix NAME-] [--ca-cn TEXT] [--leaf-cn-suffix TEXT] [--force]

  Runs on the owner's workstation only, never on a Basetool host. The CA key exists only inside
  --work, which must be a tmpfs mount point, and is destroyed at the end of the run: no file the
  run writes holds it.

  --service writes NAME.p12 (key, leaf and CA); --pem-service writes NAME.crt (the leaf) and
  NAME.key (its unencrypted PKCS#8 key) for a process that reads PEM. Those leaves are CN=NAME
  and serve both TLS ends, server and client (mutual TLS). --pem-client writes the same PEM pair
  for a client-only leaf whose CN is the given name, such as the database role it logs in as.
  The password comes from the environment only, never an argument.

Exit codes: 0 done, 1 refused or failed (nothing half-written is left behind), 2 bad invocation.
EOT
  exit 2
}

OUT=""
WORK_ROOT=""
DAYS=365
PREFIX=""
CA_CN="Profit Basetool internal CA"
LEAF_SUFFIX="Profit Basetool internal"
FORCE=0
SERVICES=""
PEM_SERVICES=""
PEM_CLIENTS=""

while [ $# -gt 0 ]; do
  case "$1" in
    --out)
      OUT="$2"
      shift 2
      ;;
    --work)
      WORK_ROOT="$2"
      shift 2
      ;;
    --days)
      DAYS="$2"
      shift 2
      ;;
    --prefix)
      PREFIX="$2"
      shift 2
      ;;
    --ca-cn)
      CA_CN="$2"
      shift 2
      ;;
    --leaf-cn-suffix)
      LEAF_SUFFIX="$2"
      shift 2
      ;;
    --service)
      SERVICES="${SERVICES}${SERVICES:+
}$2"
      shift 2
      ;;
    --pem-service)
      PEM_SERVICES="${PEM_SERVICES}${PEM_SERVICES:+
}$2"
      shift 2
      ;;
    --pem-client)
      PEM_CLIENTS="${PEM_CLIENTS}${PEM_CLIENTS:+
}$2"
      shift 2
      ;;
    --force)
      FORCE=1
      shift
      ;;
    -h | --help) usage ;;
    *)
      echo "mint-internal-tls: unknown argument: $1" >&2
      usage
      ;;
  esac
done

[ -n "$OUT" ] || {
  echo "mint-internal-tls: --out is required" >&2
  exit 2
}
[ -n "$WORK_ROOT" ] || {
  echo "mint-internal-tls: --work is required: a tmpfs mount point that holds the CA key during the run" >&2
  exit 2
}
[ -n "$SERVICES$PEM_SERVICES$PEM_CLIENTS" ] || {
  echo "mint-internal-tls: at least one --service, --pem-service or --pem-client is required" >&2
  exit 2
}
[ -n "${TLS_STORE_PASSWORD:-}" ] || {
  echo "mint-internal-tls: TLS_STORE_PASSWORD must be set in the environment" >&2
  exit 2
}
case "$DAYS" in '' | *[!0-9]*)
  echo "mint-internal-tls: --days must be a number" >&2
  exit 2
  ;;
esac
command -v keytool >/dev/null 2>&1 || {
  echo "mint-internal-tls: keytool not found (run it through mint-internal-tls-local.sh)" >&2
  exit 1
}
[ -z "$PEM_SERVICES$PEM_CLIENTS" ] || command -v openssl >/dev/null 2>&1 || {
  echo "mint-internal-tls: openssl not found, which --pem-service and --pem-client need (run it through mint-internal-tls-local.sh)" >&2
  exit 1
}
[ -d "$OUT" ] || {
  echo "mint-internal-tls: --out $OUT is not a directory" >&2
  exit 1
}
# The CA key must never reach a disk: --work has to be a tmpfs or ramfs mount point itself.
awk -v dir="$WORK_ROOT" '$2 == dir && ($3 == "tmpfs" || $3 == "ramfs") { found = 1 } END { exit !found }' \
  /proc/mounts 2>/dev/null || {
    echo "mint-internal-tls: --work $WORK_ROOT is not a tmpfs mount point; the CA key may only live in memory" >&2
    exit 1
  }

check_spec() {
  name="${1%%=*}"
  sans="${1#*=}"
  case "$name" in '' | *[!a-z0-9-]*)
    echo "mint-internal-tls: bad service name '$name'" >&2
    exit 2
    ;;
  esac
  if [ -z "$sans" ] || [ "$sans" = "$1" ]; then
    echo "mint-internal-tls: service $1 needs =SANS" >&2
    exit 2
  fi
}

check_client() {
  name="${1%%=*}"
  cn="${1#*=}"
  case "$name" in '' | *[!a-z0-9-]*)
    echo "mint-internal-tls: bad client name '$name'" >&2
    exit 2
    ;;
  esac
  if [ -z "$cn" ] || [ "$cn" = "$1" ]; then
    echo "mint-internal-tls: client $1 needs =CN" >&2
    exit 2
  fi
  case "$cn" in *[!A-Za-z0-9_.-]*)
    echo "mint-internal-tls: bad client CN '$cn' (letters, digits, '_', '.', '-')" >&2
    exit 2
    ;;
  esac
}

targets="${PREFIX}ca.crt ${PREFIX}truststore.p12"
for spec in $SERVICES; do
  check_spec "$spec"
  targets="$targets ${PREFIX}${name}.p12"
done
for spec in $PEM_SERVICES; do
  check_spec "$spec"
  targets="$targets ${PREFIX}${name}.crt ${PREFIX}${name}.key"
done
for spec in $PEM_CLIENTS; do
  check_client "$spec"
  targets="$targets ${PREFIX}${name}.crt ${PREFIX}${name}.key"
done
if [ "$FORCE" -ne 1 ]; then
  for t in $targets; do
    if [ -e "$OUT/$t" ]; then
      echo "mint-internal-tls: $OUT/$t exists; refusing to overwrite it (move it aside, or --force)" >&2
      exit 1
    fi
  done
fi

export MSYS_NO_PATHCONV=1

WORK="$WORK_ROOT/mint-$$"
mkdir "$WORK"
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT INT TERM

KS() { keytool "$@" -storepass:env TLS_STORE_PASSWORD; }

# Every key is ECDSA on NIST P-384 and every signature ECDSA with SHA-384 (REQ-SEC-070).
SIG_ALG='SHA384withECDSA'
GENKEY() {
  keytool -genkeypair -keyalg EC -groupname secp384r1 -sigalg "$SIG_ALG" "$@" \
    -storepass:env TLS_STORE_PASSWORD -keypass:env TLS_STORE_PASSWORD
}

echo "1. CA key pair (in ${WORK_ROOT} only; destroyed at the end)"
GENKEY -alias ca \
  -dname "CN=${CA_CN}, O=DAS KARTELL, C=DE" -validity "$DAYS" \
  -ext 'bc:c=ca:true,pathlen:0' -ext 'ku:c=keyCertSign,cRLSign' \
  -keystore "$WORK/ca.p12" -storetype PKCS12 >/dev/null
KS -exportcert -alias ca -keystore "$WORK/ca.p12" -rfc -file "$WORK/ca.crt" >/dev/null

echo "2. CA-only truststore"
KS -importcert -noprompt -alias ca -file "$WORK/ca.crt" \
  -keystore "$WORK/truststore.p12" -storetype PKCS12 >/dev/null

mint_leaf() {
  leaf="$1"
  GENKEY -alias basetool \
    -dname "CN=$2, OU=${LEAF_SUFFIX}, O=DAS KARTELL, C=DE" -validity "$DAYS" \
    -keystore "$WORK/${leaf}.p12" -storetype PKCS12 >/dev/null
  KS -certreq -alias basetool -sigalg "$SIG_ALG" -keystore "$WORK/${leaf}.p12" \
    -file "$WORK/${leaf}.csr" >/dev/null
  # An EC leaf signs its handshakes; RFC 5480 rules out keyEncipherment for an EC key.
  if [ -n "$4" ]; then
    KS -gencert -alias ca -sigalg "$SIG_ALG" -keystore "$WORK/ca.p12" \
      -infile "$WORK/${leaf}.csr" -outfile "$WORK/${leaf}.crt" -rfc -validity "$DAYS" \
      -ext "san=$4" -ext 'ku:c=digitalSignature' -ext "eku=$3" >/dev/null
  else
    KS -gencert -alias ca -sigalg "$SIG_ALG" -keystore "$WORK/ca.p12" \
      -infile "$WORK/${leaf}.csr" -outfile "$WORK/${leaf}.crt" -rfc -validity "$DAYS" \
      -ext 'ku:c=digitalSignature' -ext "eku=$3" >/dev/null
  fi
  KS -importcert -noprompt -alias ca -file "$WORK/ca.crt" -keystore "$WORK/${leaf}.p12" >/dev/null
  KS -importcert -noprompt -alias basetool -file "$WORK/${leaf}.crt" -keystore "$WORK/${leaf}.p12" >/dev/null
}

for spec in $SERVICES $PEM_SERVICES; do
  name="${spec%%=*}"
  sans="${spec#*=}"
  echo "3. ${name}: key pair, signed leaf [${sans}]"
  # clientAuth lets the same leaf authenticate its service to every internal server (REQ-SEC-093).
  mint_leaf "$name" "$name" 'serverAuth,clientAuth' "$sans"
done

for spec in $PEM_CLIENTS; do
  name="${spec%%=*}"
  cn="${spec#*=}"
  echo "3. ${name}: key pair, signed client leaf [CN=${cn}]"
  mint_leaf "$name" "$cn" 'clientAuth' ''
done

for spec in $PEM_SERVICES $PEM_CLIENTS; do
  name="${spec%%=*}"
  echo "3. ${name}: PEM leaf and PKCS#8 key"
  openssl pkcs12 -in "$WORK/${name}.p12" -nocerts -nodes -passin env:TLS_STORE_PASSWORD \
    | openssl pkey -out "$WORK/${name}.key"
  [ -s "$WORK/${name}.key" ] || {
    echo "mint-internal-tls: ${name}: no private key could be extracted" >&2
    exit 1
  }
done

echo "4. move the results into place, destroy the CA key"
mv -f "$WORK/ca.crt" "$OUT/${PREFIX}ca.crt"
mv -f "$WORK/truststore.p12" "$OUT/${PREFIX}truststore.p12"
for spec in $SERVICES; do
  name="${spec%%=*}"
  mv -f "$WORK/${name}.p12" "$OUT/${PREFIX}${name}.p12"
done
for spec in $PEM_SERVICES $PEM_CLIENTS; do
  name="${spec%%=*}"
  mv -f "$WORK/${name}.crt" "$OUT/${PREFIX}${name}.crt"
  mv -f "$WORK/${name}.key" "$OUT/${PREFIX}${name}.key"
done

echo
echo "Done: $targets in $OUT. The CA key no longer exists."
