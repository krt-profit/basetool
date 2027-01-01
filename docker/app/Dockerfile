ARG MODULE

FROM eclipse-temurin:27-jdk-alpine@sha256:3ce6707ba035480069ff65d12265a8806d74fe9fd761987d183dd86362def451 AS build
ARG MODULE
ARG APP_VERSION=
WORKDIR /app

COPY --chmod=755 gradlew .
COPY gradle/ gradle/
COPY build.gradle.kts .
COPY settings.gradle.kts .
COPY build-logic/ build-logic/
COPY gradle.properties lombok.config ./
COPY backend/build.gradle.kts backend/build-settings.properties backend/
COPY frontend/build.gradle.kts frontend/build-settings.properties frontend/
COPY ingest/build.gradle.kts ingest/build-settings.properties ingest/
COPY keycloak-spi/build.gradle.kts keycloak-spi/build-settings.properties keycloak-spi/
COPY test-support/build.gradle.kts test-support/build-settings.properties test-support/
COPY logging-support/build.gradle.kts logging-support/build-settings.properties logging-support/
COPY technical-support/build.gradle.kts technical-support/build-settings.properties technical-support/
COPY tls-support/build.gradle.kts tls-support/build-settings.properties tls-support/

RUN case "$MODULE" in \
        backend|frontend|ingest) ;; \
        *) echo "MODULE must be backend, frontend or ingest (got '${MODULE}')" >&2; exit 1 ;; \
    esac; \
    ./gradlew ":${MODULE}:dependencies" --no-daemon --no-configuration-cache

COPY ${MODULE}/src/main/ ${MODULE}/src/main/
COPY logging-support/src/main/ logging-support/src/main/
COPY technical-support/src/main/ technical-support/src/main/
COPY tls-support/src/main/ tls-support/src/main/
COPY frontend/oss-bundled-components.json frontend/oss-bundled-components.json
COPY healthcheck/oss-components.json healthcheck/oss-components.json
COPY backend/src/main/resources/api/openapi.json backend/src/main/resources/api/openapi.json

RUN ./gradlew ":${MODULE}:bootJar" ${APP_VERSION:+-PappVersion=$APP_VERSION} --no-daemon --no-configuration-cache

WORKDIR /app/${MODULE}/build/libs
RUN set -eu; \
    set --; \
    for f in "${MODULE}"-*.jar; do \
        case "$f" in \
            *-plain.jar|*-sources.jar) continue ;; \
            *.jar) set -- "$@" "$f" ;; \
        esac; \
    done; \
    [ "$#" -eq 1 ] && [ -f "$1" ] || { echo "Expected exactly one bootable ${MODULE}-*.jar, got $# match(es): '$*'" >&2; ls -la >&2; exit 1; }; \
    cp "$1" /app/app.jar

WORKDIR /app
COPY scripts/VerifyExternalClientArtifact.java scripts/VerifyExternalClientArtifact.java
RUN if [ "$MODULE" = backend ]; then \
        java scripts/VerifyExternalClientArtifact.java --selftest \
        && java scripts/VerifyExternalClientArtifact.java /app/app.jar; \
    fi
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted

FROM rust:1.101.0-alpine@sha256:8d4d01b8a90fa378730b35ca7a07c6dae02c95a3b4ca5e4905807206f26ae997 AS healthcheck-source
WORKDIR /work/healthcheck
RUN apk add --no-cache build-base=~0.5 cmake=~4.3 perl=~5.44 linux-headers=~7.2 python3=~3.14
COPY healthcheck/Cargo.toml healthcheck/Cargo.lock ./
COPY healthcheck/src/ src/
RUN cargo fetch --locked
COPY scripts/healthcheck-notices.py /work/healthcheck-notices.py

FROM healthcheck-source AS healthcheck-verified
COPY healthcheck/oss-components.json ./
RUN --network=none python3 /work/healthcheck-notices.py --check oss-components.json > THIRD-PARTY-NOTICES

FROM healthcheck-verified AS healthcheck-check
RUN rustup component add clippy rustfmt
COPY docker/test-tls/ /work/docker/test-tls/
RUN --network=none cargo fmt --check \
    && cargo clippy --frozen --all-targets -- -D warnings \
    && cargo test --frozen

FROM healthcheck-verified AS healthcheck-build
RUN --network=none cargo build --frozen --release

FROM eclipse-temurin:27-jre-alpine@sha256:51f686a5322c0b762dff27e8e94b4b6582d7e71321d3a23b1f3c53b4078aabc5 AS runtime-base
RUN apk upgrade --no-cache

FROM ghcr.io/krt-profit/basetool-base-app:build-52609958359-1@sha256:4022b59aea206579c0a7010679308eaa75ee5dc10be0b9b15b29c53c29a91ca1 AS runtime
WORKDIR /app

RUN addgroup -S -g 10001 app \
    && adduser  -S -u 10001 -G app -H -h /nonexistent -s /sbin/nologin app \
    && mkdir -p /app/logs \
    && chown -R 10001:10001 /app

COPY --from=build --chown=10001:10001 /app/extracted/dependencies/ ./
COPY --from=build --chown=10001:10001 /app/extracted/spring-boot-loader/ ./
COPY --from=build --chown=10001:10001 /app/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=10001:10001 /app/extracted/application/ ./
COPY --from=healthcheck-build --chmod=555 /work/healthcheck/target/release/healthcheck /app/healthcheck
COPY --from=healthcheck-build /work/healthcheck/THIRD-PARTY-NOTICES /work/healthcheck/Cargo.toml /work/healthcheck/Cargo.lock /app/healthcheck-licenses/
COPY --chmod=555 docker/app/healthcheck.sh /app/healthcheck-dev

RUN set -eu; \
    set -- /app/lib/tls-support-*.jar; \
    [ "$#" -eq 1 ] && [ -f "$1" ] || { echo "Expected exactly one /app/lib/tls-support-*.jar, got $#: '$*'" >&2; exit 1; }; \
    ln -s "$1" /app/tls-support.jar

ARG MODULE
# "false" leaves the image without its AOT cache; only a pull request's E2E stack is built that way.
ARG AOT_TRAINING=true
RUN set -eu; \
    case "$AOT_TRAINING" in \
        true) ;; \
        false) echo "[AOT] No training run: this image has no AOT cache and must not be released"; exit 0 ;; \
        *) echo "AOT_TRAINING must be true or false (got '${AOT_TRAINING}')" >&2; exit 1 ;; \
    esac; \
    env > /tmp/aot-env; \
    while IFS='=' read -r name _; do \
        case "$name" in OTEL_*) unset "$name" ;; esac; \
    done < /tmp/aot-env; \
    rm -f /tmp/aot-env; \
    layout="-XX:+UseCompactObjectHeaders"; \
    stub="aot-training.invalid"; \
    case "$MODULE" in \
        backend) set -- \
            -Dspring.datasource.url="jdbc:postgresql://${stub}:5432/none" \
            -Dspring.datasource.hikari.initialization-fail-timeout=-1 \
            -Dspring.flyway.enabled=false \
            -Dspring.jpa.hibernate.ddl-auto=none \
            -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
            -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
            -Dspring.security.oauth2.resourceserver.jwt.issuer-uri= \
            -Dspring.security.oauth2.resourceserver.jwt.jwk-set-uri="http://${stub}/certs" ;; \
        frontend) set -- \
            -Dspring.security.oauth2.client.provider.keycloak.issuer-uri="http://${stub}/realms/basetool" \
            -Dspring.security.oauth2.client.registration.keycloak.provider=aot-training \
            -Dspring.security.oauth2.client.provider.aot-training.authorization-uri="http://${stub}/auth" \
            -Dspring.security.oauth2.client.provider.aot-training.token-uri="http://${stub}/token" \
            -Dspring.security.oauth2.client.provider.aot-training.jwk-set-uri="http://${stub}/certs" \
            -Dspring.security.oauth2.client.provider.aot-training.user-name-attribute=preferred_username \
            -Dapp.backend-url="https://${stub}" \
            -Dspring.data.redis.host="${stub}" \
            -Dapp.shared-redis.host="${stub}" \
            -Dapp.session.configure-keyspace-notifications=false ;; \
        ingest) set -- \
            -Dspring.security.oauth2.resourceserver.jwt.issuer-uri= \
            -Dspring.security.oauth2.resourceserver.jwt.jwk-set-uri="http://${stub}/certs" ;; \
    esac; \
    if ! java -XX:+UnlockDiagnosticVMOptions -XX:-AOTAdapterCaching -XX:-AOTStubCaching \
            -XX:AOTCacheOutput=/app/app.aot "$layout" \
            -Dspring.context.exit=onRefresh -Dserver.ssl.enabled=false "$@" \
            -jar app.jar > /tmp/aot-training.log 2>&1; then \
        cat /tmp/aot-training.log; \
        echo "[AOT] FAILED: the training run did not complete the context refresh (see above). A bean needs a live service at refresh time; give it a stub in docker/app/Dockerfile." >&2; \
        exit 1; \
    fi; \
    [ -s /app/app.aot ] || { cat /tmp/aot-training.log; echo "[AOT] FAILED: no cache written to /app/app.aot" >&2; exit 1; }; \
    echo "[AOT] Cache created: $(wc -c < /app/app.aot) bytes"; \
    if ! java -XX:AOTCache=/app/app.aot -XX:AOTMode=on "$layout" -Xlog:aot+codecache*=info \
            -Dspring.context.exit=onRefresh -Dserver.ssl.enabled=false "$@" \
            -jar app.jar > /tmp/aot-check.log 2>&1; then \
        cat /tmp/aot-check.log; \
        echo "[AOT] FAILED: a JVM started with the runtime's layout ($layout) refuses the cache (see above)." >&2; \
        exit 1; \
    fi; \
    grep -F "[aot,codecache" /tmp/aot-check.log > /tmp/aot-codecache.log || true; \
    if grep -qvF "AOT Code Cache is empty" /tmp/aot-codecache.log; then \
        cat /tmp/aot-codecache.log; \
        echo "[AOT] FAILED: the cache holds machine code (see above); it would crash on a host with another CPU. Keep -XX:-AOTAdapterCaching -XX:-AOTStubCaching on the training run." >&2; \
        exit 1; \
    fi; \
    echo "[AOT] Cache accepted by a start under -XX:AOTMode=on $layout, and it holds no machine code"; \
    chown 10001:10001 /app/app.aot; \
    rm -rf /tmp/aot-training.log /tmp/aot-check.log /tmp/aot-codecache.log /tmp/tomcat.* /tmp/tomcat-docbase.*; \
    rm -rf /app/logs && mkdir -p /app/logs && chown 10001:10001 /app/logs; \
    echo "[AOT] Training-run logs cleared; /app/logs ships empty."

USER 10001:10001

ENTRYPOINT ["java", "-XX:AOTCache=/app/app.aot", "-jar", "/app/app.jar"]

FROM runtime AS runtime-backend
EXPOSE 11261
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --start-interval=5s --retries=3 \
    CMD ["/app/healthcheck-dev", "https://localhost:11261/actuator/health/readiness"]

FROM runtime AS runtime-frontend
EXPOSE 18081
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --start-interval=5s --retries=3 \
    CMD ["/app/healthcheck-dev", "https://localhost:18081/actuator/health/readiness"]

FROM runtime AS runtime-ingest
EXPOSE 11262
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --start-interval=5s --retries=3 \
    CMD ["/app/healthcheck-dev", "https://localhost:11262/actuator/health/readiness"]

# hadolint ignore=DL3006
FROM runtime-${MODULE:-backend}
