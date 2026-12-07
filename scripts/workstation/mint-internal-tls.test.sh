#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/../.."
MINT="scripts/workstation/mint-internal-tls.sh"

tests_run=0
tests_failed=0
check() {
  local desc="$1"
  shift
  tests_run=$((tests_run + 1))
  if "$@"; then
    echo "  ok   - ${desc}"
  else
    tests_failed=$((tests_failed + 1))
    echo "  FAIL - ${desc}"
  fi
}
refute() {
  local desc="$1"
  shift
  tests_run=$((tests_run + 1))
  if "$@"; then
    tests_failed=$((tests_failed + 1))
    echo "  FAIL - ${desc}"
  else
    echo "  ok   - ${desc}"
  fi
}

TMP="$(mktemp -d)"
trap 'rm -rf "${TMP}" "${TMP}.log"' EXIT
export TLS_STORE_PASSWORD='mint-selftest-password'
# A tmpfs mount point the mint may keep its CA key in; /dev/shm is one on Linux and in containers.
WORK="${MINT_TEST_TMPFS:-/dev/shm}"
mint() { sh "${MINT}" --work "${WORK}" "$@"; }
work_dirs() { find "${WORK}" -maxdepth 1 -name 'mint-*' -user "$(id -u)" 2>/dev/null | wc -l | tr -d '[:space:]'; }
work_dirs_before="$(work_dirs)"

entries() { keytool -list -keystore "$1" -storepass:env TLS_STORE_PASSWORD 2>/dev/null | grep -c "$2" || true; }
leaf() {
  keytool -exportcert -rfc -alias basetool -keystore "${TMP}/$1.p12" \
    -storepass:env TLS_STORE_PASSWORD >"${TMP}/$1.pem" 2>/dev/null
}
# shellcheck disable=SC2317,SC2329
verifies() { openssl verify -CAfile "${TMP}/ca.crt" "$@" >/dev/null 2>&1; }
# shellcheck disable=SC2317,SC2329
has_ext() { openssl x509 -in "$1" -noout -ext "$2" 2>/dev/null | grep -q "$3"; }
# shellcheck disable=SC2317,SC2329
has_text() { openssl x509 -in "$1" -noout -text 2>/dev/null | grep -q "$2"; }
pubkey_of_key() { openssl pkey -in "$1" -pubout 2>/dev/null; }
pubkey_of_cert() { openssl x509 -in "$1" -noout -pubkey 2>/dev/null; }
mint_rc() {
  local rc=0
  "$@" >/dev/null 2>&1 || rc=$?
  echo "${rc}"
}

echo "Scenario: a full mint"
if mint --out "${TMP}" --days 30 \
  --service 'backend=dns:backend,dns:localhost,ip:127.0.0.1' \
  --service 'ingest=dns:ingest,dns:localhost,ip:127.0.0.1' \
  --pem-service 'db-backend=dns:db-backend' \
  --pem-client 'db-app=basetool_app' >"${TMP}.log" 2>&1; then
  check "mint exits 0" true
else
  check "mint exits 0" false
  cat "${TMP}.log"
fi

files="$(cd "${TMP}" && find . -mindepth 1 | sort | tr '\n' ' ')"
check "exactly ca.crt, truststore.p12, a .p12 per service and a PEM pair per PEM service and client (got: ${files})" \
  [ "${files}" = "./backend.p12 ./ca.crt ./db-app.crt ./db-app.key ./db-backend.crt ./db-backend.key ./ingest.p12 ./truststore.p12 " ]
check "a keystore is written 0600, whatever the caller's umask" \
  [ "$(stat -c %a "${TMP}/backend.p12")" = 600 ]
check "...and so is a PEM private key" [ "$(stat -c %a "${TMP}/db-backend.key")" = 600 ]
check "the truststore holds no private key" [ "$(entries "${TMP}/truststore.p12" PrivateKeyEntry)" = 0 ]
check "...and exactly one trusted entry, the CA" [ "$(entries "${TMP}/truststore.p12" trustedCertEntry)" = 1 ]
check "a service keystore holds its own key" [ "$(entries "${TMP}/backend.p12" PrivateKeyEntry)" = 1 ]
check "...and the CA as a trusted entry" [ "$(entries "${TMP}/backend.p12" trustedCertEntry)" = 1 ]

leaf backend
leaf ingest
check "the backend leaf chains to the CA" verifies "${TMP}/backend.pem"
check "...and verifies as 'backend'" verifies -verify_hostname backend "${TMP}/backend.pem"
check "...and as 'localhost'" verifies -verify_hostname localhost "${TMP}/backend.pem"
check "...and as 127.0.0.1" verifies -verify_ip 127.0.0.1 "${TMP}/backend.pem"
refute "...but NOT as 'ingest'" verifies -verify_hostname ingest "${TMP}/backend.pem"
refute "...nor as 'keycloak'" verifies -verify_hostname keycloak "${TMP}/backend.pem"
refute "the ingest leaf does NOT verify as 'backend'" verifies -verify_hostname backend "${TMP}/ingest.pem"
check "a leaf carries serverAuth" has_ext "${TMP}/ingest.pem" extendedKeyUsage "TLS Web Server Authentication"
check "...and clientAuth, for mutual TLS" has_ext "${TMP}/ingest.pem" extendedKeyUsage "TLS Web Client Authentication"
check "...and so does a PEM leaf" has_ext "${TMP}/db-backend.crt" extendedKeyUsage "TLS Web Client Authentication"
check "a leaf's CN is its service name" sh -c "openssl x509 -in '${TMP}/ingest.pem' -noout -subject -nameopt RFC2253 | grep -q '^subject=CN=ingest,'"
check "the CA is a CA that cannot sign another CA" has_ext "${TMP}/ca.crt" basicConstraints "CA:TRUE, pathlen:0"
for pem in ca.crt backend.pem ingest.pem; do
  check "${pem}: the key is ECDSA on NIST P-384" has_text "${TMP}/${pem}" "NIST CURVE: P-384"
  check "${pem}: the signature is ECDSA with SHA-384" has_text "${TMP}/${pem}" "Signature Algorithm: ecdsa-with-SHA384"
done
check "a leaf's key usage is digitalSignature" has_ext "${TMP}/backend.pem" keyUsage "Digital Signature"
refute "...and never keyEncipherment, which an EC key cannot do" has_ext "${TMP}/backend.pem" keyUsage "Key Encipherment"

check "the PEM leaf chains to the CA and verifies as 'db-backend'" verifies -verify_hostname db-backend "${TMP}/db-backend.crt"
refute "...but NOT as 'backend'" verifies -verify_hostname backend "${TMP}/db-backend.crt"
check "the PEM leaf is ECDSA on NIST P-384" has_text "${TMP}/db-backend.crt" "NIST CURVE: P-384"
check "the PEM key is an unencrypted PKCS#8 key" grep -q '^-----BEGIN PRIVATE KEY-----$' "${TMP}/db-backend.key"
check "...on NIST P-384" sh -c "openssl pkey -in '${TMP}/db-backend.key' -noout -text | grep -q 'NIST CURVE: P-384'"
check "...belonging to the PEM leaf" [ "$(pubkey_of_key "${TMP}/db-backend.key")" = "$(pubkey_of_cert "${TMP}/db-backend.crt")" ]

check "the client leaf chains to the CA" verifies "${TMP}/db-app.crt"
check "...its CN is the given name, not the file name" sh -c "openssl x509 -in '${TMP}/db-app.crt' -noout -subject -nameopt RFC2253 | grep -q '^subject=CN=basetool_app,'"
check "...it carries clientAuth" has_ext "${TMP}/db-app.crt" extendedKeyUsage "TLS Web Client Authentication"
refute "...but not serverAuth" has_ext "${TMP}/db-app.crt" extendedKeyUsage "TLS Web Server Authentication"
refute "...and names no host" has_text "${TMP}/db-app.crt" "Subject Alternative Name"
check "...on NIST P-384" has_text "${TMP}/db-app.crt" "NIST CURVE: P-384"
check "...with its key written 0600" [ "$(stat -c %a "${TMP}/db-app.key")" = 600 ]
check "...belonging to the client leaf" [ "$(pubkey_of_key "${TMP}/db-app.key")" = "$(pubkey_of_cert "${TMP}/db-app.crt")" ]

echo "Scenario: the CA key exists nowhere after the run"
ca_pubkey="$(pubkey_of_cert "${TMP}/ca.crt")"
p12_pubkey() {
  openssl pkcs12 -in "$1" -nocerts -nodes -passin env:TLS_STORE_PASSWORD 2>/dev/null | openssl pkey -pubout 2>/dev/null
}
check "the CA public key was read" [ -n "${ca_pubkey}" ]
for key in "${TMP}"/*.key; do
  refute "$(basename "${key}") is not the CA key" [ "$(pubkey_of_key "${key}")" = "${ca_pubkey}" ]
done
for store in "${TMP}"/*.p12; do
  refute "$(basename "${store}") holds no CA key" [ "$(p12_pubkey "${store}")" = "${ca_pubkey}" ]
done
check "no work directory is left on the tmpfs" [ "$(work_dirs)" = "${work_dirs_before}" ]
check "and none in the output directory" [ -z "$(find "${TMP}" -name 'mint-*' -o -name '.mint-*')" ]

echo "Scenario: the default validity"
mkdir "${TMP}/default"
mint --out "${TMP}/default" --pem-service 'edge=dns:edge' >/dev/null 2>&1
check "without --days a leaf outlives 364 days" \
  openssl x509 -in "${TMP}/default/edge.crt" -noout -checkend $((364 * 86400))
refute "...but not 366 days: one year, REQ-SEC-070" \
  openssl x509 -in "${TMP}/default/edge.crt" -noout -checkend $((366 * 86400))
refute "...and neither does the CA" \
  openssl x509 -in "${TMP}/default/ca.crt" -noout -checkend $((366 * 86400))

echo "Scenario: refusals"
rc="$(mint_rc mint --out "${TMP}" --service 'backend=dns:backend')"
check "an existing file is not overwritten without --force (exit ${rc})" [ "${rc}" = 1 ]
check "...and a refused run leaves no work directory" [ "$(work_dirs)" = "${work_dirs_before}" ]
mkdir "${TMP}/disk"
rc="$(mint_rc sh "${MINT}" --out "${TMP}/disk" --service 'x=dns:x')"
check "no --work is refused (exit ${rc})" [ "${rc}" = 2 ]
rc="$(mint_rc sh "${MINT}" --work "${TMP}" --out "${TMP}/disk" --service 'x=dns:x')"
check "a --work on disk is refused: the CA key only lives in memory (exit ${rc})" [ "${rc}" = 1 ]
check "...and it writes nothing" [ -z "$(ls -A "${TMP}/disk")" ]
rc="$(mint_rc sh "${MINT}" --work "${WORK}/" --out "${TMP}/disk" --service 'x=dns:x')"
check "a --work that is not exactly the mount point is refused (exit ${rc})" [ "${rc}" = 1 ]
rc="$(mint_rc env -u TLS_STORE_PASSWORD sh "${MINT}" --work "${WORK}" --out "${TMP}" --service 'x=dns:x')"
check "no password in the environment is refused (exit ${rc})" [ "${rc}" = 2 ]
rc="$(mint_rc mint --service 'x=dns:x')"
check "no --out is refused (exit ${rc})" [ "${rc}" = 2 ]
rc="$(mint_rc mint --out "${TMP}" --service 'x')"
check "a service without SANs is refused (exit ${rc})" [ "${rc}" = 2 ]
rc="$(mint_rc mint --out "${TMP}" --pem-service 'x')"
check "a PEM service without SANs is refused (exit ${rc})" [ "${rc}" = 2 ]
rc="$(mint_rc mint --out "${TMP}" --pem-client 'x')"
check "a client without a CN is refused (exit ${rc})" [ "${rc}" = 2 ]
rc="$(mint_rc mint --out "${TMP}" --pem-client 'x=a,O=forged')"
check "a client CN that would add a name attribute is refused (exit ${rc})" [ "${rc}" = 2 ]
mkdir "${TMP}/key-only"
: >"${TMP}/key-only/db-backend.key"
rc="$(mint_rc mint --out "${TMP}/key-only" --pem-service 'db-backend=dns:db-backend')"
check "an existing PEM key is not overwritten without --force (exit ${rc})" [ "${rc}" = 1 ]
check "...and nothing else is written beside it" [ "$(ls "${TMP}/key-only")" = db-backend.key ]

echo "Scenario: the workstation wrapper"
if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
  mkdir "${TMP}/wrapped"
  if bash scripts/workstation/mint-internal-tls-local.sh --out "${TMP}/wrapped" --pem-service 'w=dns:w' >"${TMP}.log" 2>&1; then
    check "the wrapper mints in the pinned image without a network" true
  else
    check "the wrapper mints in the pinned image without a network" false
    cat "${TMP}.log"
  fi
  check "...a leaf that chains to the CA it wrote" openssl verify -CAfile "${TMP}/wrapped/ca.crt" "${TMP}/wrapped/w.crt"
  refute "...and no CA key beside it" [ "$(pubkey_of_key "${TMP}/wrapped/w.key")" = "$(pubkey_of_cert "${TMP}/wrapped/ca.crt")" ]
  check "...which wrote nothing else" [ "$(cd "${TMP}/wrapped" && find . -mindepth 1 | sort | tr '\n' ' ')" = "./ca.crt ./truststore.p12 ./w.crt ./w.key " ]
  rc="$(mint_rc bash scripts/workstation/mint-internal-tls-local.sh --out "${TMP}/wrapped" --work /tmp --pem-service 'v=dns:v')"
  check "the wrapper keeps --work to itself (exit ${rc})" [ "${rc}" = 2 ]
else
  echo "  skip - the workstation wrapper needs docker"
fi

echo
if [ "${tests_failed}" -eq 0 ]; then
  echo "All ${tests_run} mint-internal-tls.sh tests passed."
  exit 0
fi
echo "${tests_failed}/${tests_run} mint-internal-tls.sh test(s) failed."
exit 1
