FROM quay.io/keycloak/keycloak:26.8@sha256:b12c63c23040beff917078db3d32acfefae21383dc96362cd4b47dd7a9e3ec43 AS dist

FROM eclipse-temurin:25-jre-ubi10-minimal@sha256:c45dfd851f8f65f3e5841f5113989d9e25402c6c20fa5e983396bea7feff0bdb AS jre

FROM registry.access.redhat.com/ubi10-micro:10.3@sha256:ac15ee06158c6e68d17dafba8725ffd865d06fa7f809e3ff62d87342d16709c5 AS micro

FROM registry.access.redhat.com/ubi10:10.3@sha256:ded6adfa7b51d83bb97f5584dca763f72f4a9c3aa2fb3a210f17c3195159ad07 AS rootfs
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

FROM registry.access.redhat.com/ubi10:10.3@sha256:ded6adfa7b51d83bb97f5584dca763f72f4a9c3aa2fb3a210f17c3195159ad07 AS dist-patched
COPY --from=dist /opt/keycloak /opt/keycloak
# Keycloak 26.8 ships Guava 33.6.0 (CVE-2026-102554); a fixed Guava with the same package set replaces it.
# It keeps the shipped file name, which quarkus-application.dat indexes. The build fails once Keycloak
# ships another Guava, so the swap is dropped with that bump.
ADD --checksum=sha256:97b79ec3f2c0a6313a0c2df51ce1abdf8907e6531803467b81efcaaf99b35161 \
    https://repo1.maven.org/maven2/com/google/guava/guava/33.8.0-jre/guava-33.8.0-jre.jar /tmp/guava.jar
RUN set -eu; \
    shipped=/opt/keycloak/lib/lib/main/com.google.guava.guava-33.6.0-jre.jar; \
    set -- /opt/keycloak/lib/lib/main/com.google.guava.guava-*.jar; \
    [ "$#" -eq 1 ] && [ "$1" = "${shipped}" ] || { \
        echo "Keycloak no longer ships exactly ${shipped}: remove the Guava swap from this Dockerfile" >&2; \
        exit 1; \
    }; \
    cat /tmp/guava.jar > "${shipped}"; \
    rm /tmp/guava.jar

FROM scratch AS keycloak
COPY --from=rootfs /mnt/rootfs/ /
COPY --from=jre /opt/java/openjdk /opt/java/openjdk
COPY --from=dist-patched --chown=1000:0 /opt/keycloak /opt/keycloak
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
