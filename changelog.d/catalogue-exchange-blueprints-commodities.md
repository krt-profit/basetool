### Added

- **Exchange: Blaupausen und Rohstoffe im Spielkatalog.** Zugelassene Anwendungen können jetzt
  auch die Blaupausen mit Herstellungswerten, Rezept und Zerlege-Erträgen sowie die Blaupausen-Pools
  (Berechtigung `exchange.catalog.blueprints.read`) und die Rohstoffe und Waren mit Typ, Dichte,
  Ressourcentyp samt Frachtkisten, Raffinierziel und Ressourcengruppen (Berechtigung
  `exchange.catalog.commodities.read`) als versionierte Schnappschüsse lesen. Ihre öffentliche
  Variante liefert auch die öffentliche Katalog-Route `/catalog/v1/public/` ohne Token aus.
