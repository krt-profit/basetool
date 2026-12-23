# UC-01 — Login via Keycloak

|                |                                                                                                                      |
|----------------|----------------------------------------------------------------------------------------------------------------------|
| **Indexgruppe** | Grund-Flows |
| **Tag**        | `e2e`                                                                                                                |
| **Testklasse** | [`LoginSmokeE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/LoginSmokeE2eTest.java) · [`NavigateCookieJarRestoreE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/NavigateCookieJarRestoreE2eTest.java) · [`StoredSessionE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/StoredSessionE2eTest.java) |

## Akteur

Unauthentifizierter Besucher, der sich als synthetischer Test-User `test-admin` anmeldet.

## Vorbedingungen

- Der Stack läuft (ephemerer Stack oder Staging).
- Der Keycloak-Realm `basetool` ist importiert und enthält den User `test-admin` / `test-admin-pw` (synthetischer Wegwerf-Realm `realm-export.e2e.json`).

## Auslöser

Der Browser ruft den Spring-OAuth2-Login-Einstieg `/oauth2/authorization/keycloak` auf.

## Hauptablauf

1. Navigiere zu `<baseUrl>/oauth2/authorization/keycloak` → Redirect auf die Keycloak-Default-Loginseite.
2. `E2eSupport.submitKeycloakLogin`: warte auf den `load`-Zustand der Loginseite und ein sichtbares `#kc-login`, fülle `#username` und `#password`, klicke `#kc-login` und warte, bis der POST an `login-actions/authenticate` den Browser verlassen hat. Geht nach 10 s kein POST raus, wird genau einmal erneut geklickt.
3. Keycloak authentifiziert und leitet zurück auf die Frontend-Origin (`<baseUrl>/...`) — binnen 30 s, gemessen ab dem POST.

### Session nach geleertem Cookie-Speicher (`NavigateCookieJarRestoreE2eTest`)

4. Die Seite von `/missions` auf `about:blank` parken, eine Kopie der Cookies anlegen, den Kontext komplett von Cookies leeren, wie es WebKit bei einem abgestürzten Navigationsversuch tut, und die Kopie per `E2eSupport.restoreLostCookieJar` wieder einsetzen. Erst danach navigiert die Seite zurück auf `/missions`.

### Gespeicherte Anmeldung je Konto (`StoredSessionE2eTest`)

5. Mit `E2eSupport.authenticatedStorageState` erst `test-member`, dann `test-admin` anmelden, beide Zustände je in einem eigenen Kontext öffnen und den Namen in der Navigation lesen.
6. `test-member` zweimal anmelden und die `__Host-SESSION`-Cookies vergleichen.

## Erwartetes Ergebnis

- Der Browser landet wieder auf der Frontend-Origin (Authorization-Code-Flow abgeschlossen).
- Eine Redis-backed Spring-Session ist etabliert: der Browser-Kontext hält ein Cookie namens `__Host-SESSION` (bis 2026-09-22: `SESSION`) — die Session ist **cookie-**, nicht token-getragen.
- Der authentifizierte Zustand wird als Playwright-`storageState` nach `build/e2e/storageState.json` geschrieben (für Diagnose und manuelle Wiederverwendung; die übrigen Testklassen melden sich selbst an, siehe unten).
- **Cookie-Wiederherstellung:** Der geleerte Kontext verliert die Session, der wiederhergestellte hat sie wieder — die Grundlage des Retrys in `E2eSupport.navigate` (*Cookie-Verlust nach dem Login* in der [Übersicht](README.md)).
- **Gespeicherte Anmeldung:** Jeder Zustand gehört dem Konto, das ihn angefordert hat, und jede Anmeldung bekommt eine eigene Anwendungs-Session.

## Sonderfälle & Lehren

- Die Browser-Session trägt **kein Bearer-Token**; Token-Injection brächte nichts — es muss einmal echt durch die UI eingeloggt werden.
- Der Flow zeichnet einen Playwright-Trace nach `build/e2e/trace.zip` auf (`npx playwright show-trace build/e2e/trace.zip`).
- Ein Klick auf `#kc-login` kann **verschluckt** werden: Am 2026-09-26 (Run 36259175370, Firefox 1024×768) meldete Playwright den Klick als erledigt, aber der `onsubmit`-Handler lief nie (der Button blieb aktiv) und es ging kein POST raus; die Seite stand 30 s ausgefüllt da. Deshalb wartet der Helfer auf den POST statt auf den Klick, und Firefox startet ohne die kontextuelle Warnung vor Passwortfeldern auf `http://`-Seiten (`security.insecure_field_warning.contextual.enabled`) — Keycloak läuft im Stack auf `http://host.docker.internal:18080`. `E2eKeycloakSubmitSeamTest` (Frontend-Unit-Tests) verbietet `#kc-login` außerhalb von `E2eSupport`.
- Die ausgegebene Zeile nennt die Gesamtdauer, die Dauer vom POST bis zur Landung und die Zahl der Klicks; eine `2` dort ist ein geschluckter Klick, der sonst unsichtbar bliebe.
- **Keine App-Seite offen, solange der Cookie-Speicher leer ist.** Bleibt `/missions` offen, laufen ihre Skripte weiter: Benachrichtigungs-Stream und `unread-count` bekommen `401` mit `X-Reauthenticate`, und `krtReauth` schickt die Seite selbst zu Keycloak. Auf WebKit überholte diese Navigation die des Tests (`Cannot find web frame for the frame id`, `interrupted by another navigation`), oder ihre Antworten schrieben eigene Cookies in den wiederhergestellten Speicher (5 erwartet, 3 oder 6 gefunden). Vom 2026-11-26 bis 2026-11-29 scheiterte der Test so sechsmal in fünf Läufen auf fünf WebKit-Viewports; die Keycloak-Navigation der Seite steht auch im Frontend-Log grüner WebKit-Läufe, dort gewann nur der Test den Wettlauf. Deshalb parkt der Test die Seite vorher auf `about:blank`. `Cannot find web frame` gehört nicht zu den Abbruch-Signaturen von `E2eSupport.navigate`: WebKit meldet es, wenn eine fremde Navigation den Frame schon ersetzt hat, bevor die des Tests startet, also bei einem Wettlauf und nicht bei einem Verbindungsabbruch.
- Die **Anwendungs-Session** wird nicht über Testklassen hinweg geteilt: jede Klasse bekommt eine eigene (Isolation; Cross-Class-Session-Sharing verursachte sonst nicht-deterministische Fehlschläge). Wiederverwendet wird nur die **Keycloak-Anmeldung** desselben Kontos (`E2eSupport`): der Login-Umweg antwortet dann ohne Formular, und ohne gültige Keycloak-Session folgt das Formular wie bisher. Ändert ein Test über den `BackendSeeder` Rollen oder Mitgliedschaften, verfällt die gemerkte Anmeldung aller Konten: Das Backend merkt sich die Rechte je Keycloak-Session (REQ-SEC-056), erst eine neue zeigt die Änderung sofort. Der gespeicherte Zustand liegt je Konto in einer eigenen Datei (`build/e2e/sessions/<Konto>/auth-state.json`); eine gemeinsame Datei gab dem Zustand eines Kontos die Identität des zuletzt angemeldeten.
