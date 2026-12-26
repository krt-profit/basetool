### Added

- Loadouts lassen sich im Editor per Code teilen. Wer den Code hat, sieht das Loadout immer im aktuellen Stand, ohne Name des Besitzers, Herkunft, Qualitäten und Notizen, kann es mit dem Standard-Loadout oder einem eigenen Loadout desselben Schiffstyps vergleichen und auf ein eigenes Schiff übernehmen. Die Freigabe endet, wenn der Besitzer sie beendet, das Loadout, sein Schiff oder das Konto gelöscht oder der Schiffstyp geändert wird.
- Ein geteiltes Loadout lässt sich melden. Geschlossene Meldungen werden nach 90 Tagen gelöscht (`APP_LOADOUTS_REPORT_RETENTION_MAX_AGE`, höchstens `APP_LOADOUTS_REPORTS_PER_HOUR` Meldungen je Stunde und Mitglied).
- Neue Admin-Seite „Loadout-Meldungen“: gemeldete Loadouts, gemeldete Werte und Teilen-Sperren an einem Ort.
- Falsche Werte des Loadout-Rechners lassen sich über die API melden (`/api/v1/loadouts/{loadoutId}/value-reports`). Melden drei Mitglieder denselben Wert in dieselbe Richtung, gilt er für diesen Schiffstyp als strittig, bis ein Administrator entscheidet oder ein neuer Patch kommt.
