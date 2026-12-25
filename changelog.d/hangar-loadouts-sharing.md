### Added

- Loadouts lassen sich über die API per Code teilen (`/api/v1/loadouts/{loadoutId}/share`). Die Freigabe endet, wenn der Besitzer sie beendet, das Loadout, sein Schiff oder das Konto gelöscht oder der Schiffstyp geändert wird.
- Ein geteiltes Loadout lässt sich über die API mit seinem Code öffnen (`/api/v1/loadouts/shared`), ohne Name des Besitzers, Herkunft, Qualitäten, Notizen und Erkul-Link, und auf ein eigenes Schiff desselben Typs übernehmen.
