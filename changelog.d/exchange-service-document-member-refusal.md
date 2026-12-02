### Fixed

- **Exchange-Servicedokument.** Hat ein Mitglied die aktuellen Nutzungsbedingungen noch nicht
  akzeptiert, antwortet `GET /exchange/v1` jetzt mit `403 TERMS_NOT_ACCEPTED` statt ohne
  `installationId`. Verbundene Anwendungen wie VerseKit können dem Mitglied so sagen, was zu tun
  ist, statt den Abgleich ohne Grund abzubrechen.
