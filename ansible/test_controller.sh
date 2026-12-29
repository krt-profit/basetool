#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export TRACE="$work/events" SSH_AUTH_SOCK="$work/agent" HOME="$work"
export EXPECTED_IMAGE
EXPECTED_IMAGE=ghcr.io/krt-profit/basetool-ansible@sha256:$(printf '%064d' 1)
export EXPECTED_HASH
EXPECTED_HASH="$(bash ansible/controller.sh inputs)"
[[ "$EXPECTED_HASH" =~ ^[0-9a-f]{64}$ ]]
mkdir "$work/bin"
cat >"$work/bin/cosign" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' verify >> "$TRACE"
[[ "$1" == verify && "${!#}" == "$EXPECTED_IMAGE" ]]
[[ "$*" == *"--certificate-identity https://github.com/krt-profit/basetool/.github/workflows/ansible-controller.yml@refs/heads/main "* ]]
[[ "$*" == *"--certificate-oidc-issuer https://token.actions.githubusercontent.com "* ]]
[[ "$*" == *"-a controller-inputs=$EXPECTED_HASH "* ]]
STUB
cat >"$work/bin/docker" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' launch >> "$TRACE"
[[ "$1" == run && "$*" == *"src=$SSH_AUTH_SOCK,dst=/agent,readonly"* ]]
[[ "$*" == *"$EXPECTED_IMAGE ansible-playbook site.yml --limit fixture --check" ]]
STUB
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH"

digest=${EXPECTED_IMAGE##*@}
if bash ansible/controller.sh playbook latest; then exit 1; fi
[[ ! -e "$TRACE" ]]
if EXPECTED_HASH=invalid bash ansible/controller.sh playbook "$digest"; then exit 1; fi
[[ "$(cat "$TRACE")" == verify ]]
: >"$TRACE"
bash ansible/controller.sh playbook "$digest" --limit fixture --check
[[ "$(cat "$TRACE")" == $'verify\nlaunch' ]]
