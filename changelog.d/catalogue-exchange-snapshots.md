### Added

- **Exchange: Spielkatalog für verbundene Anwendungen.** Zugelassene Anwendungen können den
  Spielkatalog jetzt bereichsweise als versionierte Schnappschüsse lesen, zuerst die Hersteller
  (Berechtigung `exchange.catalog.manufacturers.read`) und die Gegenstände mit ihren Werten,
  Standard-Ausrüstung und Standard-Halterungen (Berechtigung `exchange.catalog.items.read`). Die Freigabe zeigt dafür eine gemeinsame
  Zeile „Den Spielkatalog des Basetools lesen“.
- **P4K-Import: Werte von Schilden, Quantenantrieben und Rüstungen.** Der Import speichert jetzt
  Regeneration, Resistenzen und Absorption je Schadensart von Schilden, Sprungweite, Spool- und
  Kalibrierwerte von Quantenantrieben sowie Schwellen und Obergrenzen je Schadensart von
  Rüstungen; der Spielkatalog liefert sie in den Werten der Gegenstände mit.
- **P4K-Import: Verbrauch, Leistungsbereiche und Fahrzeugpanzerung.** Der Import speichert jetzt
  den Strom-, Kühlmittel-, Treibstoff- und Quantentreibstoffverbrauch von Komponenten samt ihren
  Leistungsbereichen sowie Signaturen, Schadensmultiplikatoren, Durchschlagsschutz und Ablenkung
  von Fahrzeugpanzerungen; der Spielkatalog liefert sie in den Werten der Gegenstände mit.
