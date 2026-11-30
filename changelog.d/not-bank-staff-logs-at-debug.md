### Changed

- **Logging.** Das Backend schreibt die Antwort `403 NOT_BANK_STAFF` der Bank-Warteschlange für
  verbundene Anwendungen nur noch auf `DEBUG`. Ein Client wie VerseKit, bei dem die Warteschlange
  eingeschaltet ist, stellt diese Frage bei jedem Sync, für ein Mitglied ohne Bankrolle also alle
  fünf Minuten. Gezählt wird die Antwort weiterhin in `basetool_exchange_bank_refused_total`.
