### Fixed

- **Patchwechsel und gleichzeitige Auftragsänderungen.** Ein Patchwechsel hält jetzt alle
  Auftrags- und Lagerbuchungen an, bis er fertig ist; sie laufen danach weiter. Ein Lager-Wipe
  scheitert so nicht mehr an der Größe des Lagers, und Raffinerie-, Spenden-, Ankauf-, Lösch- und
  Zusammenführungsaktionen können mit ihm keine Verklemmung mehr auslösen.
