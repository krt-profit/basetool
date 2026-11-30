### Fixed

- **Monitoring.** `AcmeRenewalFailing` löst sich auf, sobald eine Zertifikatserneuerung wieder
  gelingt. Bisher meldete der Alarm nach einer erfolgreichen Erneuerung noch bis zu 26 Stunden
  weiter Fehler, weil er nur die gescheiterten Läufe zählte.
