### Fixed

- **Zertifikatserneuerung.** Der ACME-Client fordert bei der Erneuerung nur noch die Hosts aus
  `ACME_HOSTS` an. Bisher hingen die stillgelegten Namen `api.` und `keycloak.` aus dem alten
  Zertifikat mit dran, sodass jede Erneuerung scheiterte und das öffentliche Zertifikat auf den
  Ablauf zulief.
- **Monitoring.** `AcmeRenewalFailing` schlägt bei einer gescheiterten Erneuerung wieder an; die
  Regel suchte nach einer Log-Zeile, die der ACME-Client nicht mehr schreibt.
