### Fixed

- **P4K-Import.** Eine Korrektur an einem Wert, den p4kx nicht lesen konnte, übernimmt der Import
  jetzt auch bei Item-Werten, Feuermodi, Standardmontagen und Anschlüssen. Bisher meldete er sie als
  angewendet und behielt den alten Wert. Ist nicht eindeutig, welcher Eintrag gemeint ist, ändert er
  nichts und legt einen Prüffall an.
- **P4K-Korrekturen.** Bei den Standardmontagen eines Items lässt sich eine einzelne Anzahl
  korrigieren. Bisher ging nur der ganze Eintrag.
- **P4K-Import.** Eine Korrektur bricht Vorschau und Import nicht mehr ab, auch wenn sie einen
  Listeneintrag ohne Wert oder mit einem unzulässigen Wert hinterlässt. Unzulässige Werte lehnt schon
  die Eingabe ab und nennt das Feld.
- **P4K-Import.** Mehrere Korrekturen an einem Item wertet der Import gemeinsam aus, unabhängig davon,
  in welcher Reihenfolge sie angelegt wurden. Der Prüffall sagt jetzt, dass die Korrektur in diesem
  Import nicht angewandt wurde, statt das Feld für verschwunden zu erklären.
