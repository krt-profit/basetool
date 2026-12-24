### Fixed

- **P4K-Import.** Einen Wert, den p4kx nicht lesen konnte, behält der Import jetzt auch bei Aufträgen,
  Shops, Lackierungen, Fraktionen, Ruf, Blueprint-Pools, Ressourcentypen und Blueprints und nennt
  ihn in Vorschau und Bericht, ebenso bei Schiffswerten. Solange kein Import ihn bestätigt, fehlt er
  im öffentlichen Katalog.
- **P4K-Import.** Würde ein Import mehr als 5 % der gespeicherten Loadouts, Shop-Sortimente,
  Lackierungen je Schiff oder Schiffsvarianten entfernen, braucht das jetzt den Haken „Markierung
  trotzdem anwenden“, wie bei den Item-Werten. Vorschau und Bericht nennen die Zahl.
- **P4K-Import.** Hat ein Datensatz keine lesbare GUID, markiert der Import in dieser Art nichts mehr
  als entfernt. Items, Schiffe und Loadouts, die ein unvollständiger Export nicht nennt, fehlen im
  öffentlichen Katalog, bis ein Import sie wieder bestätigt.
