### Fixed

- **Navigation:** Wird eine Änderung am Menü gespeichert, das Menü aber nicht neu geladen, sagt das Basetool das jetzt und behält das angezeigte Menü. Bisher blieb es stumm, der volle Reset meldete trotzdem Erfolg, und die nächste Änderung wurde fälschlich mit „In einem anderen Fenster geändert“ abgewiesen.
- **Favoriten:** Wer eine Seite als Favorit markierte und gleich danach die Favoriten umsortierte, verlor die neue Markierung ohne Hinweis; ein gerade entfernter Favorit kam zurück. Der Fehler ist älter als diese Version. Beide Änderungen bleiben jetzt erhalten.
