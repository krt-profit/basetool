### Fixed

- **Datenbank.** Ein Schreibvorgang, dessen Eintrag gerade ein anderer Vorgang sperrt, wartet
  höchstens 30 Sekunden und endet dann mit einem Hinweis zum erneuten Versuch, statt beliebig lange
  eine Datenbankverbindung zu belegen (`APP_DB_LOCK_TIMEOUT_MS`).
