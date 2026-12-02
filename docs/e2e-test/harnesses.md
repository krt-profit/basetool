# E2E-Diagnosewerkzeuge

## Screenshots

| | |
| --- | --- |
| **Indexgruppe** | Ad-hoc-Prüfharnische (kein Use Case) |

Vier Klassen tragen `@Tag("e2e")`, sind aber keine Tests im Sinne dieser Suite: Sie gehen gegen einen **schon laufenden** lokalen Stack (`E2E_BASE_URL`), schießen Screenshots für einen visuellen Abgleich mit einem Mockup und tun nichts, solange ihre Umgebungsvariable nicht gesetzt ist. Ohne sie überspringt eine JUnit-Annahme (`assumeTrue`) in `@BeforeAll` die ganze Klasse, **bevor** ein Browser startet; in der CI erscheinen sie daher als *skipped*, nicht als grün. Gesetzt starten sie den Browser über `E2eSupport.launchBrowser`, also die Engine aus `-Pe2e.browser`.

Die Reihenfolge ist tragend: `playwrightInstall` installiert nur die Engine der Matrixzelle ([ADR-0200](../adr/0200-e2e-images-are-built-once-per-run-and-shared-as-an-artifact.md)), ein fester Chromium-Start endet daher in jeder Firefox- und WebKit-Zelle mit `initializationError` (`DriverException`). `E2eBrowserLaunchSeamTest` (Frontend-Unit-Tests) verbietet jeden direkten Engine-Start außerhalb von `E2eSupport`.

| Klasse                           | Aktiviert durch            | Prüft                                   |
|----------------------------------|----------------------------|-----------------------------------------|
| [`BlueprintsMockupCheckE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/BlueprintsMockupCheckE2eTest.java) | `BP_CHECK=true`            | Blaupausen-Master-Detail-Seite          |
| [`ItemsMockupCheckE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/ItemsMockupCheckE2eTest.java) | `PI_CHECK=true`            | Item-Seite von Mein Inventar            |
| [`MissionDesignFixesCheckE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/MissionDesignFixesCheckE2eTest.java) | `MISSION_FIX_CHECK=true`   | Design-Korrekturen der Einsatzseite     |
| [`MissionTabsMockupCheckE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/MissionTabsMockupCheckE2eTest.java) | `MISSION_ID=<uuid>`        | Tabs einer bestimmten Einsatz-Detailseite |

## Ressourcenprofil

| | |
| --- | --- |
| **Indexgruppe** | Messharnisch (kein Use Case) |
| **Testklasse** | [`FrontendAssetProfileE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/FrontendAssetProfileE2eTest.java) |

Der Browsertest trägt nur `@Tag("asset-profile")` und läuft deshalb weder in `e2eTest` noch in `smokeTest`, sondern allein über `./gradlew :frontend:assetProfileTest` mit `-PresourceProfileOutput=<Verzeichnis>` und `-PassetProfileBaselineCss=<Datei>`. Er fährt den ephemeren Stack hoch, misst in frischen Chromium-Kontexten auf einer Rechtsseite die kalt ausgelieferten Bytes der optionalen Frontend-Module und die Skriptkosten gegen eine Vergleichs-CSS und schreibt das Ergebnis in das angegebene Verzeichnis; eine andere Engine als Chromium lehnt er ab.
