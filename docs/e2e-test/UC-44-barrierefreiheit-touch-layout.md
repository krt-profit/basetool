# UC-44 — Barrierefreiheit & Layout je Geräteklasse

|                |        |
|----------------|--------|
| **Indexgruppe** | Weitere Bereiche |
| **Tag**        | `e2e` · `smoke` (`AccessibilitySmokeE2eTest`) · `e2e` (alle übrigen) |
| **Testklasse** | [`AccessibilitySmokeE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/AccessibilitySmokeE2eTest.java) · [`TouchClassLayoutE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/TouchClassLayoutE2eTest.java) · [`FilterPopoverBottomSheetE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/FilterPopoverBottomSheetE2eTest.java) · [`OverflowMenuViewportE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/OverflowMenuViewportE2eTest.java) · [`DialogA11yE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/DialogA11yE2eTest.java) · [`RowLinkHitAreaE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/RowLinkHitAreaE2eTest.java) · [`WrapActionsLayoutE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/WrapActionsLayoutE2eTest.java) · [`FilterResetTouchTargetE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/FilterResetTouchTargetE2eTest.java) · [`SiteChromeScrollPaddingE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/SiteChromeScrollPaddingE2eTest.java) · [`PageFooterE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/PageFooterE2eTest.java) · [`CandidateListLayoutE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/CandidateListLayoutE2eTest.java) · [`LongContentLayoutE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/LongContentLayoutE2eTest.java) · [`FilterPanelLayoutE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/FilterPanelLayoutE2eTest.java) |
| **Spec**       | [`ui-design-system.md`](../specs/ui-design-system.md) (REQ-UI-009, REQ-UI-013, REQ-UI-020, REQ-UI-027, REQ-UI-041) · [ADR-0172](../adr/0172-the-phone-class-gets-its-own-layout-contract.md) · [ADR-0177](../adr/0177-the-app-has-exactly-one-dialog-shape.md) · [ADR-0239](../adr/0239-the-browser-baseline-is-baseline-2025-and-trusted-types-follow.md) |

## Akteur

Ein angemeldeter Nutzer — ephemer `test-admin`, gegen Staging (nur Barrierefreiheit) der dort konfigurierte Nutzer.

## Vorbedingungen

- Eine einmal angemeldete Session.
- **Layout-Sweep:** Die Klasse läuft als **letzte** der Suite (`@Order(Integer.MAX_VALUE)`, `ClassOrderer.OrderAnnotation` in `junit-platform.properties`), damit die Tabellen die Zeilen der zerstörenden CRUD-Flows enthalten — ein frischer Stack verbirgt, was sie finden soll.

## Auslöser

Jede Seite der Pfadkataloge wird geladen und vermessen bzw. gescannt.

## Hauptablauf

### Barrierefreiheit (`AccessibilitySmokeE2eTest`)

1. Parametrisiert über `FrontendPageRoutes#A11Y_SMOKE` — `/`, `/missions`, `/orders`, `/refinery-orders`, `/hangar`, `/inventory/my` — jede Seite laden.
2. axe-core über Playwrights `evaluate` in die Seite spritzen und die Regeln `wcag2a`, `wcag2aa`, `wcag21a`, `wcag21aa` ausführen.

### Layout je Geräteklasse (`TouchClassLayoutE2eTest`)

3. Für jede Geräteklasse einen eigenen Browser-Kontext öffnen: 375×812 (Smartphone), 810×1080 und 1024×768 (Tablet hoch und quer), 1180×820 (großes Tablet quer), 1280×800 (Desktop), 1600×900 (Ultra-wide). Auf einem Pull Request messen Firefox und WebKit nur 375×812 und 1600×900 (`-Pe2e.layoutDevices` in `e2e.yml`), Chromium und der Nachtlauf alle.
4. Jede Seite aus `FrontendPageRoutes#PAGES` laden und vermessen, dazu jedes Modal der Seite öffnen; alle Befunde sammeln und erst am Ende scheitern.

### Filter als Bottom-Sheet (`FilterPopoverBottomSheetE2eTest`)

5. `/orders` in 375×812 mit Touch öffnen und „Filter" antippen.

### Überlaufmenü im Viewport (`OverflowMenuViewportE2eTest`, REQ-UI-027)

6. Auf dem Smartphone das „⋯"-Menü der Auftrags-Detailseite öffnen, dessen Knopf mitten in der Zeile sitzt.

### Dialog-Vertrag (`DialogA11yE2eTest`, REQ-UI-013, ADR-0177)

7. Den Dialog „Schiff hinzufügen" im Hangar über seinen echten Knopf öffnen, mit Escape schließen und erneut öffnen.
8. Jede Seitenroute und jede geseedete Detailseite besuchen und jeden gerenderten Dialog öffnen und schließen, die Dialoge der Seitenhülle (Schnellsuche, Tastenkürzel, Einheitenwechsel, ungespeicherte Änderungen) nur einmal je Lauf; dabei jede Trusted-Types-Verletzung der Report-only-Policy mitschneiden (ADR-0239).

### Trefferfläche der Zeilenlinks (`RowLinkHitAreaE2eTest`, REQ-UI-027)

9. Ohne Stack eine Fixture-Listentabelle mit den echten Stylesheets laden, je Geräteklasse Punkte jeder Zeile außerhalb ihrer Bedienelemente anklicken, das Überlaufmenü über einer Nachbarzeile öffnen und die Zeile per Maus und Tastatur fokussieren.

### Listen mit mehreren Aktionen je Zeile (`WrapActionsLayoutE2eTest`, REQ-UI-027)

10. Ohne Stack zwei Fixture-Listentabellen der Sternenkarten-Verwaltung mit langem Namen, langem Klassennamen und einer leeren Zelle in 375, 810 und 1280 px laden, die Lage jeder Aktion und Einstellung messen und ein abgelehntes Feld fokussieren.

### Zurücksetzen der Filter-Chips (`FilterResetTouchTargetE2eTest`, REQ-UI-009)

11. Ohne Stack die echte Chip-Leiste in einer Fixture-Seite je Geräteklasse vermessen und ihren Zurücksetzen-Knopf (`data-filter-chips-reset`) antippen.

### Kopfleiste, Footer, Tab-Leiste und Speichern-Leiste verdecken nichts (`SiteChromeScrollPaddingE2eTest`, REQ-UI-041)

12. `/profile` in 1280×720 sowie in 375×812 und 844×390 mit Touch öffnen. Die Checkbox der Blaupausen-Verfügbarkeit (`#shareBlueprintsGlobally`) vom Seitenende aus mit `scrollIntoView` (`start`, `center`, `end`) ins Bild holen, dann von beiden Seitenenden aus fokussieren.
13. Dasselbe in allen drei Größen noch einmal, nachdem eine Änderung der Profilbeschreibung (`#description`) die angeheftete Speichern-Leiste (`profile-save-bar`) eingeblendet hat.
14. In 1280×720 und 375×812 auf `/profile` den Abschnittslink „Auszahlung" und auf `/privacy` den Inhaltslink zu Abschnitt 10 anklicken.

### Footer in niedrigen Fenstern (`PageFooterE2eTest`, REQ-UI-009)

15. Ohne Stack eine Fixture-Liste mit angehefteter Speichern-Leiste und die Sternenkarte in 844×390, 1280×420 und (nur die Liste) 1280×500 sowie zum Vergleich in 1024×768 und (nur die Liste) 1280×501 laden, die Unterkanten messen und ans Seitenende scrollen. Eine Seite mit einer Zeile in 1280×420 laden.
16. In der Fixture-Liste ein Feld fokussieren und die Fensterhöhe von 620 auf 420 px und zurück ändern.

### Kandidaten der Verknüpfungsdialoge und Prüffälle (`CandidateListLayoutE2eTest`, REQ-UI-027)

17. Ohne Stack eine Fixture-Seite mit einem Eintrag eines Verknüpfungsdialogs und drei Kandidatenkarten eines Prüffalls mit kurzem bis langem Titel laden, den Eintrag in 375 und 1280 px, die Karten in 1280 px vermessen.

### Breite Inhalte in Listen und Formularzeilen (`LongContentLayoutE2eTest`, REQ-UI-009, REQ-UI-027)

18. Ohne Stack das Markup der ausgelieferten Vorlagen laden: die Schiffstypen des Hangars mit der Anzahl „128", je eine Zeile mit Löschknopf aus Auftrag, Einbuchung und Raffinerieauftrag (360, 768, 1024 und 1280 px), die drei Listen gespeicherter, eingetragener und geteilter Handelsrouten mit einem 80 Zeichen langen Wort als Name und Notiz (360, 810, 1024 und 1600 px) und alle vier Listen der Handelsrouten mit gewöhnlichen Namen bei 769 px und 100 und 125 % Textgröße.

### Filter an der Navigation (lokale Testseite)

Die Filter der Preisübersicht mit angehefteter Navigation, Leiste und Schublade öffnen.
In einem Formular mit getrennten Datums- und Zeitfeldern einen Wert setzen, ändern und löschen.

## Erwartetes Ergebnis

- Die Auswahl bleibt neben der Navigation im sichtbaren Bereich. Der Filterchip zeigt die aktuelle Uhrzeit und verschwindet beim Leeren.
- **Barrierefreiheit:** Keine Verletzung der Stufen `critical` oder `serious`. Jede Verletzung jeder Stufe wird nach `build/e2e/a11y-<seite>.txt` geschrieben und geloggt, mit Selektor, Markup und Fehlerbeschreibung jedes betroffenen Knotens (bei `color-contrast` samt Farben und Kontrastwert; bis 2026-09-25 nur die Anzahl der Knoten).
- **Layout:** Je Seite und Klasse:
  1. Die Seite scrollt nicht seitwärts (breite Tabellen scrollen in ihrem eigenen Container, nicht das Dokument).
  2. Header und — wo angeheftet — Footer belegen zusammen höchstens 33 % der Viewport-Höhe.
  3. Der Footer verhält sich je Klasse: auf dem Smartphone `static` und `--krt-footer-height: 0px`, darüber (alle gemessenen Fenster sind höher als 500 px) `fixed`, und das untere Padding von `main` deckt seine gemessene Höhe.
  4. Nichts ist abgeschnitten: kein Element ragt ohne scrollbaren Vorfahren über den rechten Rand.
  5. Eine Tabelle breiter als der Viewport hat einen scrollenden Vorfahren.
  6. Formularfelder passen in den Viewport, und ihre **wirksame** Trefferfläche (inklusive `::after`-Overlay oder aktivierendem `<label>`) erreicht auf den Touch-Klassen die 44-px-Untergrenze aus REQ-UI-009, mit deren Ausnahme für dichte Zeilenaktionen.
- Ein Abdeckungsbericht nennt jede Listenseite, die keine Zeile rendert, und eine Mindestzahl gemessener Routen je Klasse muss erreicht sein.
- **Filter-Bottom-Sheet:** Das Panel reicht über die volle Viewport-Breite, endet genau an der Oberkante der Tab-Leiste, und das Typ-Feld liegt vollständig in seinem sichtbaren Bereich (REQ-UI-027).
- **Überlaufmenü:** Das Panel öffnet unter seinem Knopf und überragt keinen der beiden Bildschirmränder.
- **Dialoge:** Jeder Dialog öffnet modal, hält den Fokus in sich, macht den Hintergrund `inert` und schließt mit Escape und ✕; der Fokus kehrt zum Auslöser zurück. Jede deklarierte `modalId` ist geprüft oder in `UNREACHED` gelistet, und keine Trusted-Types-Verletzung ist aufgetreten — eine absichtlich ausgelöste auf der ersten Seite beweist, dass der Mitschnitt sie hört. Alle Befunde scheitern gesammelt am Ende.
- **Zeilenlinks:** Jeder Punkt außerhalb eines Bedienelements öffnet den Link der eigenen Zeile; Knopf, Menü-Schalter und jeder Eintrag des offenen Menüs fangen ihre eigenen Klicks. Chevron und Titel leuchten bei Zeilen-Hover und Tastaturfokus orange, in Ruhe und beim Hover über ein Bedienelement nicht.
- **Mehrere Aktionen je Zeile:** Jede Aktion und jede Einstellung liegt in jeder Breite ganz im Kasten der Tabelle, umgebrochene Aktionen berühren sich nicht, die leere Zelle nimmt auf dem Smartphone keinen Platz ein, und ein abgelehntes Feld hat mit und ohne Fokus den roten Rand.
- **Kandidaten:** Der technische Name steht in einer eigenen Zeile unter dem Namen, und die Karten einer Reihe und ihre Vorschau-Knöpfe beginnen auf gleicher Höhe.
- **Breite Inhalte:** Die Anzahl der Schiffe steht in einer Zeile, der Löschknopf endet mit seiner Zeile, die Listen der Handelsrouten bleiben mit dem langen Wort in ihrem Kasten, und kein gewöhnliches Wort eines Namens wird getrennt.
- **Filter-Chips:** Zurücksetzen- und Hinzufügen-Knopf (`.filter-add`) sind auf den Touch-Klassen 44 px und auf dem Desktop 32 px hoch, ein Eintrag des Überlaufmenüs 44 bzw. 40 px; der Klick leert den aktiven Filter und blendet die Chip-Leiste aus.
- **Kopfleiste, Footer, Tab-Leiste und Speichern-Leiste:** Nach jeder Bewegung gehören beide Kanten der Checkbox ihr selbst, nicht der Kopfleiste, dem Footer, der Tab-Leiste oder der eingeblendeten Speichern-Leiste (Treffertest mit `elementFromPoint`). Ein Sprungziel liegt genau um seinen eigenen `scroll-margin-top` unter der Unterkante der Kopfleiste (± 2 px): nicht verdeckt und nicht um die Kopfleiste doppelt verschoben.
- **Footer in niedrigen Fenstern:** Bis 500 px Höhe liegt der Footer unter dem ersten Bildschirm und schließt am Seitenende direkt an den Inhalt an; Navigationsleiste, Speichern-Leiste, Karte und Ortsliste reichen bis zur Unterkante des Fensters. Ab 501 px ist er angeheftet, und nichts endet unter ihm. Das fokussierte Feld bleibt beim Größenwechsel an seiner Stelle (± 1 px).

## Sonderfälle & Lehren

- **Die Dialog-Tour ist die längste Methode der Suite** (bis etwa 4,5 Minuten auf WebKit) und trägt ein eigenes `@Timeout` von acht Minuten (siehe *Zeitlimit je Test* in der [Übersicht](README.md)).
- **Warum beide Tags nur bei der Barrierefreiheit:** Der axe-Scan liest nur und läuft deshalb auch im nächtlichen Staging-Smoke. Der Layout-Sweep trägt **bewusst nicht** `smoke` (Entscheidung des Eigentümers, 2026-09-13): der Smoke-Workflow hat 15 Minuten und keinen Geräte-Filter, und der Sweep öffnet jedes Modal auf jeder Route — mehr, als der nicht-destruktive Smoke-Vertrag gegen eine echte Umgebung erlaubt.
- **axe läuft trotz strikter CSP**, weil Playwrights `evaluate` in einer isolierten Welt läuft. Die Schwelle begann bei `critical`; nachdem #441 den `serious`-Rückstand abgebaut hatte, wurde sie verschärft. Die geloggten `moderate`/`minor`-Befunde sind der Weg zur nächsten Stufe.
- **810×1080 statt 768×1024.** Die Breakpoints (`width <= 768px`) sind inklusiv; ein 768 px breiter Eintrag wäre als Smartphone gerendert und gemessen worden, und das Band 769–1023 px hätte niemand geprüft.
- **Rechtecke, nicht `scrollWidth`.** Überlauf im Padding eines Containers zeigt `scrollWidth - clientWidth` nicht; dieselbe Lehre hält `MissionDatetimeSplitLayoutE2eTest` fest ([UC-45](UC-45-ui-regressionen-formular-navigation.md)).
- **Flex-`fieldset` in WebKit.** WebKit 2388 bemisst die Kinder eines `fieldset` mit `display: flex` mitunter nach ihrem Inhalt statt nach der Breite des `fieldset`, und zwar nur, wenn die Seite mit schon geladenen Schriften gelayoutet wird: Der erste Aufruf ist sauber, die folgenden meist nicht. Auf `/orders/create` stand die Materialzeile so auf 484 px in einem 375 px breiten Viewport; `min-width: 0` auf der Zeile ändert daran nichts, ein einspaltiges Grid statt Flexbox im `fieldset` schon. Prüfen lässt sich so ein Befund nur mit mehreren Aufrufen derselben Seite in einem Kontext, nicht mit einem einzelnen.
- **Ein Kontext pro Klasse** statt `setViewportSize` pro Seite: Einige Skripte werten die Media Queries beim Laden aus, und eine nachträglich verkleinerte Seite ist ein Zustand, den ein Telefon nie erreicht.
- **Artefakte nur aus Chromium.** Jede Engine misst und scheitert an ihren eigenen Befunden, aber nur die Chromium-Zelle schreibt die Screenshots nach `build/e2e-artifacts/touch-layout/` — ~430 Aufnahmen dreifach kosteten die Firefox-Zelle ihren 45-Minuten-Timeout.
- **Kaskade über Dateigrenzen.** `filters.css` lädt nach `styles.css`, beide im Layer `components`. Eine Telefonregel für `.filter-popover__panel` in `styles.css` verliert deshalb gegen die gleich spezifische Grundregel in `filters.css`: Das Panel blieb `absolute` mit `top` und `bottom` zugleich und schrumpfte auf einen Streifen unter dem Button. Die Telefonregeln einer Komponente stehen darum in ihrer eigenen Datei, nach den Grundregeln.
- **WebKit scrollt ein fokussiertes Element erst im nächsten Rendering-Update ins Bild**, nicht schon in `focus()`. Ein Treffertest direkt danach sieht mal die alte, mal die neue Lage; `ScrollClearance` wartet deshalb nach dem Fokus und nach einem Sprunglink zwei Animation-Frames.
- **Checkbox statt Textfeld.** WebKit holt ein fokussiertes Textfeld über dessen innere Textbox ins Bild. Der Innenabstand des Felds bleibt dann bis zu 12 px unter der Leiste, Text und Cursor liegen frei (REQ-UI-041). Weder das `scroll-padding` der Wurzel noch ein `scroll-margin` am Feld erreichen diese Box. Eine Checkbox holt jede Engine mit ihrer Rahmenbox ins Bild.
- **Warum das zählt:** Seit REQ-UI-020 ist die installierbare Web-App der mobile Client für iPhone und iPad.
