### Removed

- **Betrieb: HAProxy entfällt.** Die Edge läuft im Netz des Hosts und erhält 80/443 über eine
  nftables-Umleitung. `EDGE_TRUSTED_PROXY`, `EDGE_GRAFANA_UPSTREAM_VERIFY`,
  `BASETOOL_UPSTREAM_CA_HOST_PATH` und `BASETOOL_GRAFANA_UPSTREAM_CERT_HOST_PATH` entfallen; neu
  ist `BASETOOL_INTERNAL_TLS_HOST_DIR` für die PEM-Zertifikate.
