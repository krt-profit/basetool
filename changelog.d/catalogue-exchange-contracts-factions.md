### Added

- **Exchange: Aufträge und Fraktionen im Spielkatalog.** Zugelassene Anwendungen können jetzt
  auch die Aufträge mit Regeln, Abklingzeiten, Orten, Ortsabfragen und Belohnungen sowie die
  Auftragsszenarien mit ihren Stufen (Berechtigung `exchange.catalog.contracts.read`) und die
  Fraktionen mit Verbündeten, Feinden, Rufbereichen, Rängen, Perks und Spielfraktionen
  (Berechtigung `exchange.catalog.factions.read`) als versionierte Schnappschüsse lesen.
  Mitglieder erhalten dazu die englischen Anzeigenamen; Beschreibungen werden nie geliefert.
  Die öffentliche Variante der Fraktionen enthält die unverschlüsselt belegten Werte. Die
  öffentliche Variante aller drei liefert auch die öffentliche Katalog-Route `/catalog/v1/public/`
  ohne Token aus.
