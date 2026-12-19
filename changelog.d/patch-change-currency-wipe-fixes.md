### Fixed

- **Patchwechsel mit Währungs-Wipe.** Eine wartende Auszahlung aus der Bank-Kontoposition eines
  Auftrags wird jetzt immer storniert, auch wenn sie nach der Live-Zeit eingereicht wurde; Auftrag
  und Bank behalten so denselben Betrag. Ein späterer Wipe bricht nicht mehr an einer
  Gutschrift oder an alten Beträgen mit Nachkommastellen ab und zählt ein schon gestopptes Konto
  nicht doppelt.
