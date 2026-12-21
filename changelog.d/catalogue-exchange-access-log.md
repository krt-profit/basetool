### Added
- Katalog-Exchange: Jeder Katalogabruf wird mit einer Zeile `catalog read` protokolliert – unter einem Pseudonym des Mitglieds (HMAC der Konto-ID), nie unter der Konto-ID selbst – und je Client, Domäne und Ergebnis gezählt; das Exchange-Dashboard zeigt die neue Zeile „Catalogue requests“.
- Monitoring: Der Alarm `ExchangeCatalogLimitSustained` meldet einen Client, der zwei Stunden lang dauerhaft an die Katalog-Limits stößt; das Runbook nennt die Abschaltwege.
- Konfiguration: Neue Umgebungsvariable `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` (mindestens 32 Zeichen, `openssl rand -hex 32`); unter `prod` startet das Ingest-Gateway ohne sie nicht.
- Datenschutz: Verarbeitungstätigkeit A13 „Katalogschnittstelle“ und ein Absatz zu Katalogabrufen in Abschnitt 13 der Datenschutzerklärung.
