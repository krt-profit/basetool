### Security

- **Konten.** Ein in Keycloak deaktiviertes Konto bleibt im Basetool gesperrt, sobald der
  Benutzerabgleich die Sperre gesehen hat. Ein noch gültiges älteres Login hebt sie nicht mehr auf,
  und zwischengespeicherte Rechte verfallen sofort. Nach einer Wiederfreischaltung in Keycloak
  stellt „Jetzt synchronisieren“ den Zugang direkt wieder her.
