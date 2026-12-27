# UC-57 — Loadouts: anlegen, bearbeiten, teilen & im Einsatz wählen

| | |
| --- | --- |
| **Indexgruppe** | Weitere Bereiche |
| **Tag** | `browser-sensitive`, `e2e` · [`hangar-loadouts.md`](../specs/hangar-loadouts.md) |
| **Testklasse** | [`ShipLoadoutsE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/ShipLoadoutsE2eTest.java) · [`ShipLoadoutTypingE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/ShipLoadoutTypingE2eTest.java) · [`LoadoutSharingE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/LoadoutSharingE2eTest.java) |

## Akteur

- `test-admin` besitzt die Schiffe der ersten beiden Klassen, das Schiff mit der Notiz und das geteilte Loadout der
  Handyansicht. Die übrigen geteilten Loadouts liest das Konto als Administrator mit.
- `test-member` besitzt die übrigen geteilten Loadouts und das Schiff im Einsatz.
- `test-order-reader` nimmt am Einsatz teil und sieht das gewählte Loadout nur.

## Vorbedingungen

- Eingeloggte Sessions (UC-01); alle drei Konten sind Mitglieder der IRIDIUM-Staffel.
- Jeder Test legt sein Schiff mit eigenem Schiffstyp an: Slots und Werksteile kommen per JDBC, das Schiff über die
  API. Deshalb laufen die Klassen nur auf einem Stack, den sie selbst verwalten (`STACK.managesStack()`).

## Hauptablauf

### Loadouts eines Schiffs (`ShipLoadoutsE2eTest`)

1. Öffne `/hangar/ships/<id>/loadouts`, übernimm das Standard-Loadout, benenne es, kopiere, markiere und lösche es. Eine
   zweite Seite desselben Mitglieds zieht nach.
2. Ändere den Namen auf zwei Seiten. Die zweite zeigt den gespeicherten Namen und behält den getippten.
3. Wähle per Tastatur ein Teil, leere einen Slot, setze Herkunft und „Wer schießt?", ändere mehrere gleiche Slots auf
   einmal und verschiebe einen Eintrag samt Notiz.
4. Speichere auf zwei Seiten verschiedene Slots. Übernimm danach einmal die eigenen Änderungen und verwirf sie einmal.
5. Lege auf dem Handy viele Loadouts und eines mit dem längsten Namen an und klappe mehrere gleiche Slots per Tastatur auf.
6. Lass die Werteleiste auf dem Handy mehrere Zeilen hoch werden.

### Tippen, während eine Antwort eintrifft (`ShipLoadoutTypingE2eTest`)

1. Halte die Antwort auf eine frühere Änderung zurück, tippe eine Qualität oder drücke „Speichern", und lass die Antwort
   dann durch.
2. Markiere das Loadout als aktiv und tippe währenddessen in ein Feld.
3. Klappe auf vier Handygrößen die Werteliste auf.

### Teilen, Notiz und Einsatz (`LoadoutSharingE2eTest`)

1. Teile ein Loadout, öffne den Link mit einem anderen Konto, vergleiche es und übernimm es als eigenes Loadout.
2. Benenne das Loadout um und beende die Freigabe, einmal als Administrator und einmal als Besitzer per Tastatur.
3. Öffne das Loadout eines anderen Mitglieds im Fenster und schalte „Nur Abweichungen vom Standard" ein.
4. Speichere eine private Notiz, lade die Seite neu und lösche die Notiz per Tastatur.
5. Wähle im Einsatz das Loadout für das eigene Schiff und öffne es als anderer Teilnehmer.
6. Öffne auf dem Handy ein geteiltes Loadout und klappe seine Werte auf.

## Erwartetes Ergebnis

- Jede Änderung erscheint ohne Neuladen, auch auf der zweiten Seite ([REQ-FE-001](../specs/frontend-ajax-mutations.md)).
- Nach einem Konflikt geht keine Änderung verloren: Übernommene Änderungen stehen neben denen der anderen Seite,
  verworfene wurden nicht geschrieben.
- Eine eintreffende Antwort nimmt weder das Getippte noch den Fokus noch den Tastendruck weg.
- Die offene geteilte Seite folgt dem neuen Namen und zeigt nach dem Ende der Freigabe „Signal verloren".
- Mit dem Schalter bleiben nur abweichende Slots und die Slots darüber stehen.
- Der andere Teilnehmer sieht die Teile des gewählten Loadouts, aber nicht seinen Namen.
- Auf dem Handy läuft keine Seite seitlich über (360 px, die Loadout-Seite auch 375 px). Der Tab des offenen Loadouts
  bleibt im Blick, und auch eine mehrzeilige Werteleiste lässt die Speicherleiste frei (375 und 412 px).

## Sonderfälle & Lehren

- **Live-Sync wartet auf den Fokus.** Liegt er in dem Bereich, den eine fremde Änderung ersetzen würde, wartet sie hinter
  dem Knopf `#krt-livesync-pill` (REQ-FE-010). Wer im Test eine zweite Seite folgen lassen will, nimmt den Fokus vorher
  heraus oder drückt den Knopf.
- **Ein Druck auf den Tab, der schon offen ist, wechselt nichts.** Der Fokus bleibt dann auf dem Tab, und Fremdänderungen
  warten. Ein Test, der wechseln will, geht über ein anderes Loadout (REQ-LOADOUT-032).
