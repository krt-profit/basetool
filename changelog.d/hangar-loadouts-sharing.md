### Added

- Loadouts lassen sich über die API per Code teilen (`/api/v1/loadouts/{loadoutId}/share`). Die Freigabe endet, wenn der Besitzer sie beendet, das Loadout, sein Schiff oder das Konto gelöscht oder der Schiffstyp geändert wird.
- Ein geteiltes Loadout lässt sich über die API mit seinem Code öffnen (`/api/v1/loadouts/shared`), ohne Name des Besitzers, Herkunft, Qualitäten, Notizen und Erkul-Link, und auf ein eigenes Schiff desselben Typs übernehmen.
- Ein geteiltes Loadout lässt sich über die API melden (`/api/v1/loadouts/shared/reports`); Administratoren sehen und schließen die Meldungen und können die Freigabe beenden (`/api/v1/loadouts/reported-shares`). Geschlossene Meldungen werden nach 90 Tagen gelöscht (`APP_LOADOUTS_REPORT_RETENTION_MAX_AGE`, höchstens `APP_LOADOUTS_REPORTS_PER_HOUR` Meldungen je Stunde und Mitglied).
- Falsche Werte des Loadout-Rechners lassen sich über die API melden (`/api/v1/loadouts/{loadoutId}/value-reports`). Melden drei Mitglieder denselben Wert in dieselbe Richtung, gilt er für diesen Schiffstyp als strittig, bis ein Administrator entscheidet oder ein neuer Patch kommt.
