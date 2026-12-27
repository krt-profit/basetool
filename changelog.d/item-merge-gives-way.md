### Fixed

- **Item-Aufträge.** Führt der Katalogabgleich gerade zwei doppelte Einträge desselben Items
  zusammen, lässt er einer Produktionsbuchung jetzt den Vortritt und versucht es kurz danach
  erneut. Bisher konnte die Buchung dabei mit einem Fehler abbrechen.
- **Lager, Materialbörse, Versorgung und Ankauf.** Wer genau dann ein Item neu einträgt, bekommt
  jetzt den zusammengeführten Eintrag statt einer Fehlermeldung.
- **P4K-Import.** Ist ein Eintrag gerade in Benutzung, sagt die Prüfliste das und bittet um einen
  neuen Versuch, statt eine zwischenzeitliche Änderung zu melden.
