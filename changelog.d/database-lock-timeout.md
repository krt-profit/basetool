### Fixed

- **Datenbank.** Ein Schreibvorgang, dessen Eintrag gerade ein anderer Vorgang sperrt, wartet
  höchstens 25 Sekunden und wird dann abgebrochen, statt beliebig lange eine Datenbankverbindung zu
  belegen (`APP_DB_LOCK_TIMEOUT_MS`). Der Wert muss unter `APP_DB_QUERY_TIMEOUT_MS` liegen, sonst
  startet das Backend nicht.
