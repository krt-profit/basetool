FROM quay.io/keycloak/keycloak:26.8@sha256:787cf57bff6f1b363a17e15bb87e08b9807159c67c22dc643cf794b740157504 AS dist

FROM eclipse-temurin:25-jre-ubi10-minimal@sha256:83294cb6709f96553833aec5bdf60057860d034e47c3ded4edf183bdd142508a AS jre

FROM registry.access.redhat.com/ubi10-micro:10.3@sha256:1521ee33ad17174d49e378027232eaf0ca114288e4db3a1d9e6a1a73febfd805 AS micro

FROM registry.access.redhat.com/ubi10:10.3@sha256:7494c76b006644073236523ae5c1f5fb45755746848438ea614460fab0094767 AS rootfs
COPY --from=micro / /mnt/rootfs/
# The upgrade brings the micro root to the UBI 10 repositories' current packages; the pinned digest is only
# the starting point, so an image is as patched as its build day.
# kc.sh calls grep, sed and xargs, which UBI micro lacks; the micro rpm database lets dnf add only those.
# glibc-langpack-en must match the micro root's glibc, so dnf resolves the versions against that root.
# hadolint ignore=DL3041
RUN set -eu; \
    dnf upgrade -y --installroot /mnt/rootfs --releasever 10 --setopt install_weak_deps=false --nodocs; \
    dnf install -y --installroot /mnt/rootfs --releasever 10 --setopt install_weak_deps=false --nodocs \
        grep sed findutils glibc-langpack-en; \
    dnf --installroot /mnt/rootfs clean all; \
    rm -rf /mnt/rootfs/var/cache/* /mnt/rootfs/var/log/dnf* /mnt/rootfs/var/log/hawkey.log; \
    echo "keycloak:x:0:root" >> /mnt/rootfs/etc/group; \
    echo "keycloak:x:1000:0:keycloak user:/opt/keycloak:/sbin/nologin" >> /mnt/rootfs/etc/passwd

FROM scratch AS runtime-base
COPY --from=rootfs /mnt/rootfs/ /

FROM ghcr.io/krt-profit/basetool-base-keycloak:build-52609958359-1@sha256:d22e14c9b79ed4f1c3d501166082b8b038ec989cd2c2edd0e26554f1dfd59c93 AS keycloak
COPY --from=jre /opt/java/openjdk /opt/java/openjdk
COPY --from=dist --chown=1000:0 /opt/keycloak /opt/keycloak
ENV JAVA_HOME=/opt/java/openjdk \
    PATH=/opt/java/openjdk/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
    LANG=en_US.UTF-8 \
    KC_RUN_IN_CONTAINER=true
USER 1000
EXPOSE 8080 8443 9000
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]

FROM eclipse-temurin:27-jdk-alpine@sha256:3ce6707ba035480069ff65d12265a8806d74fe9fd761987d183dd86362def451 AS spi
WORKDIR /app
COPY --chmod=755 gradlew .
COPY gradle/ gradle/
COPY build.gradle.kts settings.gradle.kts gradle.properties lombok.config ./
COPY build-logic/ build-logic/
COPY backend/build.gradle.kts backend/build-settings.properties backend/
COPY frontend/build.gradle.kts frontend/build-settings.properties frontend/
COPY ingest/build.gradle.kts ingest/build-settings.properties ingest/
COPY keycloak-spi/build.gradle.kts keycloak-spi/build-settings.properties keycloak-spi/lombok.config keycloak-spi/
COPY test-support/build.gradle.kts test-support/build-settings.properties test-support/
COPY logging-support/build.gradle.kts logging-support/build-settings.properties logging-support/
COPY technical-support/build.gradle.kts technical-support/build-settings.properties technical-support/
COPY tls-support/build.gradle.kts tls-support/build-settings.properties tls-support/
RUN ./gradlew :keycloak-spi:dependencies --no-daemon --no-configuration-cache
COPY keycloak-spi/src/main/ keycloak-spi/src/main/
RUN set -eu; \
    ./gradlew :keycloak-spi:jar --no-daemon --no-configuration-cache; \
    set --; \
    for f in keycloak-spi/build/libs/keycloak-spi-*.jar; do \
        case "$f" in \
            *-plain.jar|*-sources.jar) continue ;; \
            *.jar) set -- "$@" "$f" ;; \
        esac; \
    done; \
    [ "$#" -eq 1 ] && [ -f "$1" ] || { echo "Expected exactly one keycloak-spi-*.jar, got $#: '$*'" >&2; exit 1; }; \
    cp "$1" /app/keycloak-spi.jar

FROM keycloak AS sandbox
COPY --from=spi /app/keycloak-spi.jar /opt/keycloak/providers/keycloak-spi.jar
COPY keycloak-theme/krt-theme/ /opt/keycloak/themes/krt-theme/
COPY docker/sandbox/keycloak/realm-basetool.json /opt/keycloak/data/import/realm-basetool.json
COPY --chmod=755 docker/sandbox/keycloak/entrypoint.sh /opt/keycloak/bin/sandbox-entrypoint.sh
ENTRYPOINT ["/opt/keycloak/bin/sandbox-entrypoint.sh"]
CMD ["start-dev", "--import-realm", "--cache=local"]

# The last stage is the default target: the production image.
FROM keycloak AS runtime
