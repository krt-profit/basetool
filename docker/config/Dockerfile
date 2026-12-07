FROM scratch

COPY docker-compose.yml /config/docker-compose.yml
COPY docker-compose.monitoring.yml /config/docker-compose.monitoring.yml
COPY docker/maintenance /config/docker/maintenance
COPY docker/edge /config/docker/edge
COPY docker/acme /config/docker/acme
COPY docker/postgres /config/docker/postgres
COPY docker/redis /config/docker/redis
COPY docker/keycloak /config/docker/keycloak
COPY keycloak-theme /config/keycloak-theme
COPY monitoring /config/monitoring
COPY quadlet /config/quadlet
COPY docker/config/host-scripts.sha256 /config/host-scripts.sha256
