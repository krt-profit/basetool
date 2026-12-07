### Security

- **Interne Verbindungen.** Alle Verbindungen zwischen den Diensten – Datenbanken, Redis, Keycloak
  und Monitoring eingeschlossen – laufen nur noch über TLS 1.3 mit P-384-Zertifikaten, und beide
  Seiten weisen sich mit einem Zertifikat aus. Jeder Dienst nimmt nur die Dienste an, die ihn
  aufrufen dürfen. Die interne CA gibt es nur noch während einer Zertifikatsausstellung.
