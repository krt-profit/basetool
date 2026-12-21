### Added

- **Exchange: Sternenkarte und Shops im Spielkatalog.** Zugelassene Anwendungen können jetzt die
  Objekte der Sternenkarte mit Typ, Elternobjekt, Sternensystem, Position und Lager
  (Berechtigung `exchange.catalog.starmap.read`) und die Shops mit Ort, Art, Marke, Objekt der
  Sternenkarte und Artikelliste (Berechtigung `exchange.catalog.shops.read`) als versionierte
  Schnappschüsse lesen. Mitglieder erhalten zur Sternenkarte den englischen Anzeigenamen; die
  Shops gibt es nur für Mitglieder und ohne Preise. Die öffentliche Variante der Sternenkarte
  liefert auch die öffentliche Katalog-Route `/catalog/v1/public/` ohne Token aus.
