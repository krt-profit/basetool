### Added

- **Exchange: öffentlicher Spielkatalog ohne Anmeldung.** Der Gateway kann die öffentliche
  Variante des Spielkatalogs unter `/catalog/v1/public/` ohne Token ausliefern, damit Anwendungen
  ihn auch für Nutzer ohne Basetool-Konto laden. Die Route ist standardmäßig und in Produktion
  abgeschaltet (`BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED`).
