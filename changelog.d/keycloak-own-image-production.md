### Security

- **Keycloak.** Der Anmeldeserver läuft auf einem eigenen Image (`basetool-keycloak`) mit Java 25
  und handelt TLS bevorzugt mit dem hybriden Post-Quanten-Schlüsseltausch `X25519MLKEM768` aus. Das
  Image wird mit jedem Release signiert, geprüft und ausgeliefert; die Umstellung und jede neue
  Keycloak-Linie wendet der Betreiber einmal mit `deploy.sh --force` an.
