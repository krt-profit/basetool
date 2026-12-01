# UC-48 — Schiffsliste importieren: Auswahl im Ergebnis

|                |                                                                                                                                    |
|----------------|------------------------------------------------------------------------------------------------------------------------------------|
| **ID**         | UC-48                                                                                                                              |
| **Tag**        | `e2e`                                                                                                                              |
| **Testklasse** | [`HangarImportChoiceE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/HangarImportChoiceE2eTest.java) · [`HangarImportLoanerChoiceE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/HangarImportLoanerChoiceE2eTest.java) |

## Akteur

Authentifiziertes Mitglied (`test-order-reader`). Beide Klassen legen Schiffe eigener Schiffstypen
an und zählen nur diese, deshalb teilen sie sich den Hangar; kein anderer Hangar-Test nutzt ihn.

## Vorbedingungen

- Eingeloggte Session (UC-01).
- UEX-Katalog per JDBC geseedet (`uex-catalog-seed.sql`) mit dem Hersteller „E2E Manufacturer".
- `HangarImportChoiceE2eTest`: zwei Schiffstypen per `seedSql("/hangar-import-choice-seed.sql")`:
  „E2E Choice Hornet Mk I" und „E2E Choice Hornet Mk II". Ohne das Herstellerwort „E2E" passt der
  Name „Choice Hornet" auf beide (REQ-HANGAR-019).
- `HangarImportLoanerChoiceE2eTest`: per `seedSql("/hangar-import-loaner-seed.sql")` das
  Konzeptschiff „E2E Matrix Carrier" (ohne P4K-GUID, mit dem Konzept-Merkmal der Matrix), der
  flugbereite Typ „E2E Matrix Runabout" und eine angewandte Revision der Loaner-Matrix mit der
  einen Zeile Carrier → Runabout, deren beide Texte bestätigt und zugeordnet sind (REQ-HANGAR-015,
  REQ-HANGAR-032).

## Auslöser

Der User lädt über „Schiffsliste importieren" einen CCU-Game-Fleetview-Export hoch: zwei Einträge
„Choice Hornet" (`HangarImportChoiceE2eTest`) oder je einen Eintrag „E2E Matrix Carrier" und
„E2E Matrix Runabout" (`HangarImportLoanerChoiceE2eTest`).

## Hauptablauf

### Mehrdeutiger Name (`HangarImportChoiceE2eTest`)

1. Navigiere zu `/hangar` und setze den Marker `window.__krtNoReload`.
2. Setze die Datei auf `hangar-import-file`; warte auf die Antwort des `POST /hangar/import/ships`.
3. Das Import-Ergebnis zeigt „Nicht eindeutig: 1" und unter `hangar-import-ambiguous` den Namen mit
   einer Auswahl aus „Nicht importieren" und den beiden Schiffen; `hangar-import-apply` ist
   deaktiviert.
4. Wähle „E2E Choice Hornet Mk II"; der Knopf wird aktiv. Klicke ihn und warte auf den zweiten
   `POST /hangar/import/ships`.
5. Schließe das Ergebnis über `#import-result-close`.

### Möglicher Loaner (`HangarImportLoanerChoiceE2eTest`)

1. Navigiere zu `/hangar` und setze den Marker `window.__krtNoReload`.
2. Setze die Datei auf `hangar-import-file`; warte auf die Antwort.
3. Das Ergebnis zeigt „Importiert: 1", „Mögliche Loaner (nicht importiert): 1", die Zeile „Neue
   Loaner durch diesen Import" mit dem Runabout und unter `hangar-import-possible-loaners` eine
   Kachel des Runabouts mit „Laut Matrix Loaner für E2E Matrix Carrier"; „Als Loaner überspringen"
   ist gewählt, `hangar-import-apply` ist sichtbar und deaktiviert.
4. Schließe das Ergebnis. Die Liste zeigt den Carrier als eigenes Schiff und den Runabout als
   Loaner, aber keinen eigenen Runabout.
5. Lade dieselbe Datei erneut hoch: „Importiert: 0", „Bereits im Hangar: 1", wieder eine Kachel des
   Runabouts mit der Voreinstellung „Als Loaner überspringen", keine Zeile neuer Loaner.
6. Wähle „Als eigenes Schiff importieren"; der Knopf wird aktiv. Klicke ihn und warte auf den
   dritten `POST /hangar/import/ships`.
7. Schließe das Ergebnis über `#import-result-close`.

## Erwartetes Ergebnis

- `HangarImportChoiceE2eTest`: Der zweite Lauf meldet „Importiert: 2" und „Nicht eindeutig: 0";
  Auswahlbereich und Knopf sind ausgeblendet. Nach dem Schließen stehen zwei `hangar-ship-row` mit
  „E2E Choice Hornet Mk II" in der Liste, ohne dass die Seite neu geladen hat (REQ-FE-001).
- `HangarImportLoanerChoiceE2eTest`: Der Lauf mit der Auswahl meldet „Importiert: 1" und „Bereits
  im Hangar: 1"; Abschnitt „Mögliche Loaner", seine Kennzahl und der Knopf sind ausgeblendet. Nach
  dem Schließen stehen genau ein eigener Carrier, ein eigener Runabout und der Runabout-Loaner in
  der Liste, ohne dass die Seite neu geladen hat (REQ-FE-001).

## Sonderfälle & Lehren

- **Der Lauf mit der Auswahl schickt dieselbe Datei** mit dem JSON-Teil `choices`
  (`{choices, importAsOwned}`). Der Import ordnet vor dem Anlegen zu, deshalb legt er nur die
  gewählten Schiffe an.
- **Das Schließen vergisst die Datei.** „Auswahl importieren" braucht die Datei des offenen
  Ergebnisses; nach dem Schließen startet erst ein neuer Upload eine neue Auswahl. Nichts bleibt
  gespeichert, jeder Lauf schlägt den möglichen Loaner neu vor.
- **Eigene Schiffe und Loaner unterscheidet das Attribut `data-loaner`** der Zeile. Der Test zählt
  den Titel `.cell-title`, nicht den ganzen Zeilentext: Die Zeile des Carriers nennt den Loaner,
  den er gewährt, und die Loaner-Zeile das Schiff, das ihn gewährt.
- **Die Matrix-Revision gilt für den Rest des Laufs.** Der Seed legt sie erst im `@BeforeAll`
  dieser Klasse an; nur das Konto `test-order-reader` hält Schiffe ihrer Typen.
- Beide Tests brauchen den ephemeren Stack (`assumeTrue(STACK.managesStack())`), weil sie den
  Katalog per JDBC ergänzen.
