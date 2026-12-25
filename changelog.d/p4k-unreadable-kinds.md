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
- **P4K-Import.** Kann p4kx eine Zutat eines Blueprints nicht lesen, behält der Import das ganze
  Rezept und die Rückgabe beim Zerlegen und meldet beides, statt die Zutat wegzulassen. Liefert eine
  Korrektur den fehlenden Wert, übernimmt der Import das Rezept; fehlt noch ein weiterer, öffnet die
  Korrektur einen Prüffall. Ein so ergänztes Rezept steht nicht im öffentlichen Katalog.
- **P4K-Import.** Eine einzelne unbrauchbare Zahl im Export oder in einer Korrektur bricht den Import
  nicht mehr ab. Eine Korrektur mit einer unbekannten Zutaten-Art öffnet einen Prüffall, statt die
  Zutat stillschweigend wegzulassen.
