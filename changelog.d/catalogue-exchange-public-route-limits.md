### Added

- **Exchange: Grenzen für den öffentlichen Spielkatalog.** Der Gateway begrenzt die öffentliche
  Route je Netz auf 120 Anfragen pro Minute, insgesamt auf 1200 pro Minute und auf 50 Abrufe je
  Netz, Katalogbereich und UTC-Tag; ein `304` zählt nicht. Der Tageszähler liegt in Redis unter
  einem täglich wechselnden Pseudonym, nie unter der IP-Adresse; neue Umgebungsvariable
  `BASETOOL_INGEST_PUBLIC_CATALOG_PSEUDONYM_KEY`. Metriken, Alarme und ein Dashboard-Bereich
  überwachen die Route.
