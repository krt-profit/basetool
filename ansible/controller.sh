#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
registry=ghcr.io/krt-profit/basetool-ansible
identity=https://github.com/krt-profit/basetool/.github/workflows/ansible-controller.yml@refs/heads/main
client=docker
checkout=$PWD
if [[ ${1:-} == check-desktop ]]; then
  client=docker.exe
  checkout=$(wslpath -m "$PWD")
fi
runtime=(--rm --platform linux/amd64 --read-only --tmpfs "/tmp:rw,nosuid,nodev,mode=1777"
  --security-opt no-new-privileges --cap-drop ALL)
for path in ansible/site.yml ansible/roles ansible/ansible.cfg; do
  runtime+=(--mount "type=bind,src=$checkout/$path,dst=/work/$path,readonly")
done

controller_inputs() {
  sha256sum .github/requirements/ansible-lint.txt ansible/{controller.Dockerfile,controller.Dockerfile.dockerignore,controller_collections.py,test_controller_collections.py,collections.lock.json} \
    | sha256sum | cut -d' ' -f1
}

image_ref() {
  if [[ ! $1 =~ ^sha256:[0-9a-f]{64}$ ]]; then
    echo "Expected the published controller SHA-256 digest" >&2
    exit 1
  fi
  printf '%s@%s' "$registry" "$1"
}

check_controller() {
  local image
  if (($# == 0)); then
    image=$("$client" buildx build --platform linux/amd64 --load -q -f ansible/controller.Dockerfile .)
  else
    image=$(image_ref "$1")
  fi
  "$client" run "${runtime[@]}" --network none \
    --mount "type=bind,src=$checkout/ansible/.ansible-lint,dst=/work/ansible/.ansible-lint,readonly" \
    "$image" sh -ec '
      mkdir -p ~ /tmp/lint
      cp -R /work/ansible/. /tmp/lint
      cd /tmp/lint
      printf "[basetool_hosts]\nlocalhost ansible_connection=local\n" >/tmp/inventory.ini
      export ANSIBLE_CONFIG=/tmp/lint/ansible.cfg ANSIBLE_INVENTORY=/tmp/inventory.ini
      ansible-galaxy collection list
      ansible-playbook --syntax-check site.yml
      ansible-lint --offline
    '
}

playbook() {
  local image fingerprint
  image=$(image_ref "${1:-}")
  fingerprint=$(controller_inputs)
  shift
  cosign verify --certificate-identity "$identity" \
    --certificate-oidc-issuer https://token.actions.githubusercontent.com \
    -a "controller-inputs=$fingerprint" "$image" >/dev/null
  [[ -t 0 ]] && runtime+=(-t)
  docker run "${runtime[@]}" -i \
    --mount "type=bind,src=$PWD/ansible/inventory,dst=/work/ansible/inventory,readonly" \
    --mount "type=bind,src=$PWD/scripts,dst=/work/scripts,readonly" \
    --mount "type=bind,src=$HOME/.ssh/known_hosts,dst=/etc/ssh/ssh_known_hosts,readonly" \
    --mount "type=bind,src=${SSH_AUTH_SOCK:?Start a dedicated SSH agent},dst=/agent,readonly" \
    --env SSH_AUTH_SOCK=/agent --env 'ANSIBLE_SSH_COMMON_ARGS=-o StrictHostKeyChecking=yes' \
    "$image" ansible-playbook site.yml "$@"
}

case "${1:-}" in
  report)
    {
      echo '### Controller input lock (before verification)'
      echo
      sed 's/^/    /' ansible/collections.lock.json
    } >>"${GITHUB_STEP_SUMMARY:?}"
    ;;
  inputs) controller_inputs ;;
  check | check-desktop) shift && check_controller "$@" ;;
  playbook) shift && playbook "$@" ;;
  *)
    echo "Usage: $0 check [DIGEST] | check-desktop | report | playbook DIGEST [OPTIONS] | inputs" >&2
    exit 2
    ;;
esac
