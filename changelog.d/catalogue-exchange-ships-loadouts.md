### Added

- **Exchange: Schiffe und Standardausrüstungen im Spielkatalog.** Zugelassene Anwendungen können
  jetzt die Schiffs- und Fahrzeugtypen mit Hersteller, Fahrzeugart, Variantengruppe, Werten,
  Frachtraum, Tags und passenden Lackierungen (Berechtigung `exchange.catalog.ships.read`) und
  ihre Standardausrüstungen (Berechtigung `exchange.catalog.loadouts.read`) als versionierte
  Schnappschüsse lesen. Mitglieder erhalten dazu den englischen Anzeigenamen, die Rolle und die
  Karriere; die öffentliche Variante enthält nur die unverschlüsselt belegten Werte. Die
  öffentliche Variante beider liefert auch die öffentliche Katalog-Route `/catalog/v1/public/`
  ohne Token aus.
