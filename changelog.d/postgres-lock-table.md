### Changed

- **Datenbank.** `db-backend` hat eine viermal so große Sperrtabelle (`max_locks_per_transaction`
  256 statt 64), damit „Globales Lager leeren“ und der Lager-Wipe eines Patchwechsels auch bei einem
  sehr großen Lager nicht mit „out of shared memory“ abbrechen. Der neue Alarm
  `PostgresLockTableFilling` warnt, wenn die Tabelle dauerhaft über die Hälfte gefüllt ist; das
  PostgreSQL-Dashboard zeigt die Auslastung.
