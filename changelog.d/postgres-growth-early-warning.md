### Added

- **Monitoring: Frühwarnung für die Datenbank.** `PostgresTableSeqScanHeavy` meldet eine Tabelle über
  2000 Zeilen, die eine Stunde lang mit mehr als 1000 Zeilen/s sequenziell gelesen wird (ein fehlender
  Index), `PostgresDatabaseOutgrowsSharedBuffers` eine Anwendungsdatenbank über 80 % von
  `shared_buffers`. Das PostgreSQL-Dashboard zeigt beides.
