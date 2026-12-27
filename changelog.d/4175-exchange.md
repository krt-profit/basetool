### Added
- **Handelsrouten: Flüge auf dem Server.** Position, gehandelte Mengen und Preise, Meldungen und Bearbeitungsschritte eines
  Flugs sind auf jedem Gerät gleich. Der Flug nennt das Gerät der letzten Änderung, und ein Schritt, der verspätet oder
  doppelt ankommt, ändert nichts mehr. Neue Einstellungen für den Betrieb: `traderoute.flight.*`.
- **Handelsrouten: geflogene Route behalten.** Eine geflogene Route ersetzt die gespeicherte oder die Einheitsroute, aus der
  sie kam, oder wird eine neue. Gespeichert wird ein Plan zu heutigen Preisen, nie, was wirklich gekauft wurde.
- **Handelsrouten: Ende eines Einsatzflugs.** Wer den Einsatz verwaltet, kann den gemeinsamen Flug beenden oder in den Plan
  zurückschreiben. Mit dem Einsatz endet auch der Flug.
- **Verbundene Anwendungen: Handelsrouten berechnen.** Eine freigegebene Anwendung rechnet mit dem Recht
  `exchange.traderoutes.plan` Routen für dich wie das Werkzeug selbst, solange es eingeschaltet ist. Noch hat keine Anwendung
  eines der neuen Rechte.
- **Verbundene Anwendungen: gespeicherte Routen.** Eine Anwendung liest deine gespeicherten Routen und kann sie mit
  `exchange.traderoutes.write` anlegen, umbenennen, ersetzen und löschen. Eine Route mit einem Hangarschiff oder Loadout, das
  sie nicht lesen darf, sieht sie nur in der Liste, ohne Zahlen.
- **Verbundene Anwendungen: Routen öffnen und bearbeiten.** Eine Anwendung öffnet eine gespeicherte oder per Code geteilte
  Route, plant sie neu, optimiert sie und fragt nach weiteren Stopps und mehr Fracht.
- **Verbundene Anwendungen: Stopps bewerten.** Eine Anwendung liest die gemeinsamen Bewertungen und kann mit
  `exchange.stopratings.write` deine eigenen Meldungen abgeben und löschen.
- **Verbundene Anwendungen: Route fliegen.** Mit `exchange.traderoutes.fly` startet, führt und beendet eine Anwendung deinen
  Flug und liest deine beendeten Flüge. Es ist derselbe Flug wie auf der Website, und ein laufender wird nie ersetzt.
- **Stopp-Bewertungen erst ab mehreren Mitgliedern.** Der gemeinsame Wert erscheint ab drei Mitgliedern, die Verteilung der
  Meldungen ab fünf; ziehen Mitglieder ihre Meldung zurück, verschwinden beide wieder. Das gilt auch für Admins.
- **Datenschutzerklärung: Handelsrouten, Bewertungen und Flüge.** Sie nennt, was gespeichert wird, wer es sieht und wann es
  gelöscht wird.
