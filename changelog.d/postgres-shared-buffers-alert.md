### Fixed

- **Datenbank.** `db-backend` bekommt 512 MB `shared_buffers` statt 384 MB, weil die Datenbank mit den
  neuen P4K-Daten auf 336 MB gewachsen war und `PostgresDatabaseOutgrowsSharedBuffers` auslöste.
- **P4K-Import.** Der Änderungsbericht behält die nicht zugeordneten Einträge einer Art nur noch beim
  letzten vollständigen Lauf, statt dieselbe Liste bei jedem APPLY erneut zu speichern; ältere Läufe
  zeigen weiter ihre Zahlen (Migration V517).
- **Katalog.** Die täglichen UEX- und Wiki-Abgleiche schreiben bei Items und Blueprints nur noch
  geänderte Spalten, statt die gespeicherten Wiki-Daten jedes Mal neu abzulegen.
