FROM python:3.14-trixie@sha256:1a2244eb9c1f40330594e20bc12c862ec8c3aba4ad6f8d027305f24e5330f561 AS python

FROM python AS builder
WORKDIR /build
COPY .github/requirements/ansible-lint.txt ansible/collections.lock.json ansible/controller_collections.py ./
ENV PIP_DISABLE_PIP_VERSION_CHECK=1 PIP_NO_CACHE_DIR=1 PIP_ONLY_BINARY=:all: PIP_REQUIRE_HASHES=1
RUN python -I controller_collections.py > collections.txt \
    && python -m pip download --dest wheels -r ansible-lint.txt \
    && python -m pip download --dest wheels --no-deps -r collections.txt
COPY ansible/test_controller_collections.py ./
RUN --network=none python -m venv /opt/controller \
    && /opt/controller/bin/python -m pip install --no-cache-dir --no-index --find-links=wheels -r ansible-lint.txt \
    && /opt/controller/bin/python -m pip check \
    && /opt/controller/bin/python -m unittest test_controller_collections \
    && /opt/controller/bin/python -I controller_collections.py --install wheels /opt/collections

FROM python AS controller
COPY --from=builder /opt/ /opt/
ENV PATH="/opt/controller/bin:${PATH}" HOME=/tmp/controller \
    ANSIBLE_COLLECTIONS_PATH=/opt/collections ANSIBLE_COLLECTIONS_SCAN_SYS_PATH=false \
    ANSIBLE_CONFIG=/work/ansible/ansible.cfg ANSIBLE_COLLECTIONS_ON_ANSIBLE_VERSION_MISMATCH=error \
    PYTHONNOUSERSITE=1 PYTHONDONTWRITEBYTECODE=1
WORKDIR /work/ansible
RUN --network=none useradd --uid 1000 --home-dir /tmp/controller --no-create-home controller
USER 1000:1000
RUN --network=none test -x /usr/bin/ssh && test "$(id -un)" = controller \
    && ansible --version && ansible-lint --version
