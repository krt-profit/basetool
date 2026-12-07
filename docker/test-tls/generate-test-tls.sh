#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

export TLS_STORE_PASSWORD='basetool-test'

LOCAL='dns:localhost,dns:host.docker.internal,ip:127.0.0.1,ip:10.0.2.2'

# The monitoring plane reads PEM; each process holds its own leaf (REQ-SEC-093).
MONITORING=(
  "prometheus=dns:prometheus,${LOCAL}"
  "grafana=dns:grafana,${LOCAL}"
  "loki=dns:loki,${LOCAL}"
  "tempo=dns:tempo,${LOCAL}"
  "alloy=dns:alloy,${LOCAL}"
  "alertmanager=dns:alertmanager,${LOCAL}"
  "blackbox-exporter=dns:blackbox-exporter,${LOCAL}"
  "node-exporter=dns:node-exporter,${LOCAL}"
  "podman-exporter=dns:podman-exporter,${LOCAL}"
  "postgres-exporter=dns:postgres-exporter-backend,dns:postgres-exporter-keycloak,${LOCAL}"
  "redis-exporter=dns:redis-session-exporter,dns:redis-shared-exporter,${LOCAL}"
)

pem_args=()
for spec in "${MONITORING[@]}"; do
  pem_args+=(--pem-service "${spec}")
  rm -f "basetool-test-${spec%%=*}.crt" "basetool-test-${spec%%=*}.key"
done

rm -f basetool-test-ca.crt basetool-test-truststore.p12 \
  basetool-test-backend.p12 basetool-test-frontend.p12 basetool-test-ingest.p12 basetool-test-keycloak.p12 \
  basetool-test-edge.p12 basetool-test-db-client.crt basetool-test-db-client.key

bash ../../scripts/workstation/mint-internal-tls-local.sh --out . --prefix basetool-test- --days 7300 \
  --ca-cn 'Profit Basetool TEST CA - NOT FOR PRODUCTION' \
  --leaf-cn-suffix 'basetool test stack - NOT FOR PRODUCTION' \
  --service "backend=dns:backend,dns:backend-dev,${LOCAL}" \
  --service "frontend=dns:frontend,dns:frontend-dev,${LOCAL}" \
  --service "ingest=dns:ingest,dns:ingest-dev,${LOCAL}" \
  --service "keycloak=dns:keycloak,dns:keycloak-dev,${LOCAL}" \
  --service "edge=dns:edge,${LOCAL}" \
  "${pem_args[@]}" \
  --pem-client "db-client=basetool"

echo
ls -l basetool-test-*
