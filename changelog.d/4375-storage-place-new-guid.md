### Changed

- **P4K-Import:** Bekommt eine Stadt oder Raumstation im Spiel eine neue Kennung, folgt ihr Lagerort
  automatisch. Bestände, Schiffe und Aufträge bleiben an ihrem Ort. Steht nicht zweifelsfrei fest,
  welches neue Objekt es ist, bleibt alles, wie es war, und der Import legt einen Prüffall an.
  Das gilt auch, wenn der Mengenschutz den Import zurückhält, in dem die neue Kennung zuerst steht.
- **P4K-Import:** Verschwindet der Ort eines Lagerorts aus dem Spiel, entsteht dafür ein eigener Prüffall,
  auch wenn ein Admin den Lagerort ohne Spielerlager schon behalten hatte.
