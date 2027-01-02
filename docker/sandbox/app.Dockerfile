ARG BASE=sandbox-base
# hadolint ignore=DL3006
FROM ${BASE}

COPY --chown=10001:10001 docker/sandbox/SANDBOX /app/SANDBOX
