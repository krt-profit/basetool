### Fixed

- **P4K-Import.** Eine Korrektur an einem Wert, den p4kx nicht lesen konnte, übernimmt der Import
  jetzt auch bei Item-Werten, Feuermodi, Standardmontagen und Anschlüssen. Bisher meldete er sie als
  angewendet und behielt den alten Wert. Ist nicht eindeutig, welcher Eintrag gemeint ist, ändert er
  nichts und legt einen Prüffall an.
- **P4K-Korrekturen.** Bei den Standardmontagen eines Items lässt sich eine einzelne Anzahl
  korrigieren. Bisher ging nur der ganze Eintrag.
- **P4K-Import.** Eine Korrektur ohne Wert auf einen Listeneintrag bricht Vorschau und Import nicht mehr
  ab.
