### Security

- **Proxy-Protokolle ohne Suchbegriffe.** Fehlermeldungen des Proxys schreiben Suchbegriffe,
  Übergabe-IDs und Anmeldecodes aus der Adresse nicht mehr mit, sondern nur noch `?***`.
- **Uploads nur so groß wie nötig.** Der Proxy nimmt pro Bereich nur noch so große Anfragen an, wie
  dort gebraucht werden: 65 MB für den P4K-Import, 9 MB für Schiffs- und Blueprint-Importe, 3 MB
  für den Raffinerie-Import, sonst 2 MB. Auch der Blueprint-Import im Admin-Bereich lehnt Dateien
  über 8 MB ab.
- **Anmeldung nur über die eigene Adresse.** Weitergeleitete Adress- und Portangaben kommen nur noch
  vom Proxy selbst; nach Anmeldung und Abmeldung führt Keycloak nur noch zur genauen
  Rücksprungadresse der Web-App zurück.
