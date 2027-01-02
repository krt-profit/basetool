# Changelog

## [Unreleased]

## [v1.31.1](https://github.com/krt-profit/basetool/releases/tag/v1.31.1) - 2027-01-02

### Added

- **Routenplaner** – Du kannst festlegen, wie viele Warenarten jedes Schiff gleichzeitig transportiert. Voreingestellt sind drei. Mit 0 hebst du die Begrenzung auf.

- **Routenplaner** – An den Stopps siehst du, bei welchen Schiffen du Kistengrößen, Platz im Frachtraum oder die Nutzung des Ladedocks prüfen solltest. Passt die geplante Menge nur teilweise in ganze Kisten, siehst du auch die passende Menge.

### Changed

- **Katalog** – Für den größeren Spielkatalog stehen der Datenbank 768 statt 512 MiB Pufferspeicher zur Verfügung.

- The route planner shows how much cargo depends on unconfirmed demand and looks for an alternative route with reported quantities for every sale. Inventory at a destination no longer counts as its buying capacity.

- **Routenplaner** – Die Auswahl von Schiffen, Terminals und Waren steht beim Öffnen schneller bereit.

- Backend, frontend and ingest use a shared native Rust readiness check in production to reduce CPU bursts. Production Compose requires the separate CA-only truststore.

- Failed native checks report a fixed failure phase. Backend GC and safepoint timings help operators identify JVM pauses during readiness checks.

- **Routenplaner** – Die Abfragen für die Schiffsauswahl und die Marktdaten starten bereits beim Laden der übrigen Seitenfunktionen.

- **Routenplaner.** Die Schiffsauswahl öffnet sich bei wiederholten Besuchen schneller, weil
  der Planer die Daten zu Schiffstypen und Antrieben wiederverwendet.

- **Routenplaner** – Die Auswahl öffnet sich ohne Wartezeit auf die Karte, die Flugansicht und den Routeneditor. Diese Teile lädt der Planer bei Bedarf.

- **Handelsrouten.** Die Schiffsauswahl öffnet sich bei großen Hangars schneller. Gespeicherte Loadouts lädt der Planer erst für ausgewählte Schiffe. Bei einem Fehler kannst du das Laden direkt am Schiff erneut versuchen.

- Lato 2.015 expands character coverage in the web interface, sign-in page and PDF exports.

## [v1.31.0](https://github.com/krt-profit/basetool/releases/tag/v1.31.0) - 2026-12-31

### Added

- Blueprint recipe: each projectile fire mode shows its base alpha, theoretical damage per second
  and flight distance from the P4K catalogue.

- Blueprint recipe: a new block shows the crafted item's values with every ingredient quality
  combined, by the same formula as VerseKit (p4kx formula v1), including each fire mode's alpha
  and DPS; toggles choose which option and optional ingredients count.

- **Blueprint-Pools aus dem P4K.** Der P4K-Import übernimmt die Blueprint-Pools mit ihren Slots,
  ihrem Gesamtgewicht und den Aufträgen, die aus ihnen ziehen (Migration V523). Der Importbericht
  zählt sie als eigene Art.

- **P4K-Korrekturen.** Die neue Seite „P4K-Korrekturen“ listet alle Korrekturen der P4K-Daten mit
  Filtern nach Quelle, Typ, Datensatz und Feld; Kuratoren legen dort Korrekturen an, ändern und heben
  sie auf, ohne die Seite neu zu laden. Review-Fälle und Zeilen des Änderungsberichts verlinken
  direkt auf die passende Korrektur; das scmdb-Panel ist vom P4K-Import auf diese Seite umgezogen.

- **Aufträge aus dem P4K.** Der P4K-Import übernimmt alle Aufträge, Unteraufträge und
  Auftragsszenarien mit Titel, Beschreibung, Regeln, Abholorten, Belohnungen und Ruf-Anforderungen,
  auch noch nicht veröffentlichte mit ihren Kennzeichen (Migration V526). Der Importbericht zählt
  sie als eigene Arten.

- **UEX-Fraktionen am P4K-Ruf.** Der P4K-Import verknüpft jede Fraktion (Ruf) über ihren Namen,
  sonst über den Namen ihrer Spielfraktion, mit einer UEX-Fraktion; mehrdeutige oder fehlende
  Treffer öffnen einen Prüffall. Die neue Admin-Seite „Fraktionen“ setzt, löst oder übergibt eine
  Verknüpfung von Hand; eine Verknüpfung von Hand übersteht jeden Import und wird protokolliert.

- **Exchange: Spielkatalog für verbundene Anwendungen.** Zugelassene Anwendungen können den
  Spielkatalog jetzt bereichsweise als versionierte Schnappschüsse lesen, zuerst die Hersteller
  (Berechtigung `exchange.catalog.manufacturers.read`) und die Gegenstände mit ihren Werten,
  Standard-Ausrüstung und Standard-Halterungen (Berechtigung `exchange.catalog.items.read`). Die Freigabe zeigt dafür eine gemeinsame
  Zeile „Den Spielkatalog des Basetools lesen“.

- **P4K-Import: Werte von Schilden, Quantenantrieben und Rüstungen.** Der Import speichert jetzt
  Regeneration, Resistenzen und Absorption je Schadensart von Schilden, Sprungweite, Spool- und
  Kalibrierwerte von Quantenantrieben sowie Schwellen und Obergrenzen je Schadensart von
  Rüstungen; der Spielkatalog liefert sie in den Werten der Gegenstände mit.

- **P4K-Import: Verbrauch, Leistungsbereiche und Fahrzeugpanzerung.** Der Import speichert jetzt
  den Strom-, Kühlmittel-, Treibstoff- und Quantentreibstoffverbrauch von Komponenten samt ihren
  Leistungsbereichen sowie Signaturen, Schadensmultiplikatoren, Durchschlagsschutz und Ablenkung
  von Fahrzeugpanzerungen; der Spielkatalog liefert sie in den Werten der Gegenstände mit.

- **P4K-Import: Anschlüsse aus der Gegenstandsdefinition.** Der Import speichert jetzt je Gegenstand
  die Anschlüsse, die seine Definition festlegt, mit Größen, Typen, Tags und Anzeigenamen; der
  Spielkatalog liefert sie ohne Anzeigenamen zusammen mit den Tags der Gegenstände mit.

- Katalog-Exchange: Eigene Limits für die Katalogdomänen – 60 Anfragen pro Minute je Mitglied, 600 je Client und 10 Übertragungen pro Mitglied, Domäne und Tag; erneutes Lesen einer Version am selben Tag, der Einstieg und `304` sind frei, `resolve` von Items zählt je 500 Referenzen.

- Verbundene Anwendungen: Administratoren können die drei Katalog-Limits je Client überschreiben; das Service-Dokument nennt sie unter `limits`.

- **Exchange: korrigierte Katalogwerte sind markiert.** Jede Zeile des Spielkatalogs nennt in
  `corrections` die gelieferten Werte, die Kuratoren oder scmdb korrigiert haben, mit dem Rohwert
  der Spieldateien; Mitglieder sehen zusätzlich Begründung, Beleg, Quelle und bestätigenden Build.

- Katalog-Exchange: Jeder Katalogabruf wird mit einer Zeile `catalog read` protokolliert – unter einem Pseudonym des Mitglieds (HMAC der Konto-ID), nie unter der Konto-ID selbst – und je Client, Domäne und Ergebnis gezählt; das Exchange-Dashboard zeigt die neue Zeile „Catalogue requests“.

- Monitoring: Der Alarm `ExchangeCatalogLimitSustained` meldet einen Client, der zwei Stunden lang dauerhaft an die Katalog-Limits stößt; das Runbook nennt die Abschaltwege.

- Konfiguration: Neue Umgebungsvariable `BASETOOL_EXCHANGE_CATALOG_PSEUDONYM_KEY` (mindestens 32 Zeichen, `openssl rand -hex 32`); unter `prod` startet das Ingest-Gateway ohne sie nicht.

- Datenschutz: Verarbeitungstätigkeit A13 „Katalogschnittstelle“ und ein Absatz zu Katalogabrufen in Abschnitt 13 der Datenschutzerklärung.

- **Exchange: öffentlicher Spielkatalog ohne Anmeldung.** Der Gateway kann die öffentliche
  Variante des Spielkatalogs unter `/catalog/v1/public/` ohne Token ausliefern, damit Anwendungen
  ihn auch für Nutzer ohne Basetool-Konto laden. Die Route ist standardmäßig und in Produktion
  abgeschaltet (`BASETOOL_EXCHANGE_PUBLIC_CATALOG_ENABLED`).

- **Exchange: Grenzen für den öffentlichen Spielkatalog.** Der Gateway begrenzt die öffentliche
  Route je Netz auf 120 Anfragen pro Minute, insgesamt auf 1200 pro Minute und auf 50 Abrufe je
  Netz, Katalogbereich und UTC-Tag; ein `304` zählt nicht. Der Tageszähler liegt in Redis unter
  einem täglich wechselnden Pseudonym, nie unter der IP-Adresse; neue Umgebungsvariable
  `BASETOOL_INGEST_PUBLIC_CATALOG_PSEUDONYM_KEY`. Metriken, Alarme und ein Dashboard-Bereich
  überwachen die Route.

- **Exchange: Blaupausen und Rohstoffe im Spielkatalog.** Zugelassene Anwendungen können jetzt
  auch die Blaupausen mit Herstellungswerten, Rezept und Zerlege-Erträgen sowie die Blaupausen-Pools
  (Berechtigung `exchange.catalog.blueprints.read`) und die Rohstoffe und Waren mit Typ, Dichte,
  Ressourcentyp samt Frachtkisten, Raffinierziel und Ressourcengruppen (Berechtigung
  `exchange.catalog.commodities.read`) als versionierte Schnappschüsse lesen. Ihre öffentliche
  Variante liefert auch die öffentliche Katalog-Route `/catalog/v1/public/` ohne Token aus.

- **P4K-Import: Ressourcentypen.** Der Import übernimmt die Ressourcentypen des P4K-Katalogs mit
  ihren Standard-Frachtkisten je Größe (Migration V536); Importbericht und Korrekturseite führen
  sie als eigene Art.

- **Exchange: Aufträge und Fraktionen im Spielkatalog.** Zugelassene Anwendungen können jetzt
  auch die Aufträge mit Regeln, Abklingzeiten, Orten, Ortsabfragen und Belohnungen sowie die
  Auftragsszenarien mit ihren Stufen (Berechtigung `exchange.catalog.contracts.read`) und die
  Fraktionen mit Verbündeten, Feinden, Rufbereichen, Rängen, Perks und Spielfraktionen
  (Berechtigung `exchange.catalog.factions.read`) als versionierte Schnappschüsse lesen.
  Mitglieder erhalten dazu die englischen Anzeigenamen; Beschreibungen werden nie geliefert.
  Die öffentliche Variante der Fraktionen enthält die unverschlüsselt belegten Werte. Die
  öffentliche Variante aller drei liefert auch die öffentliche Katalog-Route `/catalog/v1/public/`
  ohne Token aus.

- **Exchange: Schiffe und Standardausrüstungen im Spielkatalog.** Zugelassene Anwendungen können
  jetzt die Schiffs- und Fahrzeugtypen mit Hersteller, Fahrzeugart, Variantengruppe, Werten,
  Frachtraum, Tags und passenden Lackierungen (Berechtigung `exchange.catalog.ships.read`) und
  ihre Standardausrüstungen (Berechtigung `exchange.catalog.loadouts.read`) als versionierte
  Schnappschüsse lesen. Mitglieder erhalten dazu den englischen Anzeigenamen, die Rolle und die
  Karriere; die öffentliche Variante enthält nur die unverschlüsselt belegten Werte. Die
  öffentliche Variante beider liefert auch die öffentliche Katalog-Route `/catalog/v1/public/`
  ohne Token aus.

- **Exchange: Sternenkarte und Shops im Spielkatalog.** Zugelassene Anwendungen können jetzt die
  Objekte der Sternenkarte mit Typ, Elternobjekt, Sternensystem, Position und Lager
  (Berechtigung `exchange.catalog.starmap.read`) und die Shops mit Ort, Art, Marke, Objekt der
  Sternenkarte und Artikelliste (Berechtigung `exchange.catalog.shops.read`) als versionierte
  Schnappschüsse lesen. Mitglieder erhalten zur Sternenkarte den englischen Anzeigenamen; die
  Shops gibt es nur für Mitglieder und ohne Preise. Die öffentliche Variante der Sternenkarte
  liefert auch die öffentliche Katalog-Route `/catalog/v1/public/` ohne Token aus.

- Monitoring: Das Edge-Zugriffsprotokoll führt den Cache-Status; das Exchange-Dashboard zeigt für den öffentlichen Katalog die Trefferquote des Seiten-Caches und die Seitenantworten nach Cache-Status.

- **Sprungpunkte.** Das Basetool holt täglich die Sprungverbindungen zwischen den Sternsystemen von UEX. Der Lauf steht in der Verwaltung unter den Sync-Berichten.

- **P4K-Import.** Der Import übernimmt für jeden Port eines Ausstattungsbaums, ob der Port wechselbar
  und sichtbar ist. Kennzeichen, die p4kx nicht deutet, stehen je Lauf einmal im Änderungsbericht.

- **P4K-Import.** Nennt ein Port eine Art, die das Basetool noch keinem Ausstattungsslot zugeordnet
  hat, steht sie mit der Zahl der Ports im Änderungsbericht.

- **P4K-Import.** Der Import speichert zu jedem Frachtraster die Kapazität, die passenden
  Containergrößen und ob es nur abgebautes Material aufnimmt.

- **P4K-Import.** Der Import speichert den Schaden von Raketen, Torpedos und Bomben je Schadensart, die
  Zeiten von Salven und Ladeschüssen und die Einheit der erzeugten Energie und Kühlung.

- **P4K-Import.** Der Import speichert die EM- und IR-Signatur jedes Bauteils und die Energiepools
  jedes Schiffs.

- **P4K-Import.** Der Import speichert die Geschwindigkeiten und Drehraten jeder Flugsteuerung.

- **P4K-Import.** Der Import speichert zu jedem Schritt einer Abfolge die Pause mit ihrer Einheit
  und die Wiederholungen.

- **P4K-Import.** Der Import speichert je Feuermodus Durchschlag, Schadensabfall, Hitze und
  Anlaufzeit und je Turm, ob der Pilot ihn abfeuern kann.

- **P4K-Import.** Der Import speichert die Werte der fest verbauten Teile von Spielerschiffen, die
  kein eigener Gegenstand sind. Sie stehen im Änderungsbericht als „Werksteile ohne Gegenstand“.

- **Entfernungen zwischen Umlaufbahnen.** Das Basetool holt täglich die Entfernungen zwischen den Umlaufbahnen von UEX. Der Lauf steht in der Verwaltung unter den Sync-Berichten.

- **Stopp-Grenzen für Handelsrouten einstellbar (Betrieb):** `traderoute.limits.search` und
  `traderoute.limits.route` legen fest, wie viele Stopps eine Routensuche plant und wie viele eine
  Route höchstens hat (Standard je 10). Der Start schlägt fehl, wenn die Suchgrenze über der
  Routengrenze liegt.

- **Hangar:** „Meine Schiffe" lässt sich nach dem Ort filtern; Liste, Zähler und Einsatzbereitschaft folgen, und der Browser merkt sich die Auswahl.

- **Mein Inventar:** Die Einträge lassen sich nach dem Ort filtern, auch zusammen mit der Suche; zur Wahl stehen die Orte der eigenen Einträge.

- **Raffinerie:** Die Auftragsliste lässt sich nach dem Ort filtern; die Zähler der Ansichten folgen.

- Die Sternenkarten-Verwaltung zeigt die UEX-Städte und -Raumstationen, die noch auf ein Kartenobjekt warten, und meldet, wenn ein Ort länger als sieben Tage ohne Lagerort bleibt.

- **P4K-Import.** Der Import speichert zu jedem Objekt der Sternenkarte die Quantenreise-Radien und
  ob es Ziel, Hindernis oder für Quantenreisen gesperrt ist.

- **P4K-Import.** Der Import speichert die Ladezeiten und die Gebühren der automatischen Verladung je
  Kistengröße.

- **P4K-Import.** Der Import speichert je Schiffstyp die Frachtkapazität ohne reine Erzladeflächen und
  ob sie vollständig angegeben ist.

- **P4K-Import.** Der Import speichert zu jedem Sprungtor die Größe des größten Schiffs, das hindurch
  passt.

- **Open-Source-Lizenzen:** Die Seite nennt three.js, die Bibliothek der 3D-Ansicht der Sternenkarte.

- **P4K-Import.** Der Import speichert zu den Objekten der Sternenkarte die Ausstattung, die
  Beschreibung, bei Himmelskörpern den Radius, die Kennung der Fraktion und die Rechtsprechung mit
  ihrem Namen. Diesen Namen zeigt die Sternenkarte vor dem von UEX.

- **P4K-Import.** Der Import speichert das Kartensymbol jedes Objekts der Sternenkarte. Daran erkennt
  die Sternenkarte Landezonen und Stationen; dafür braucht es nach dem Update einen neuen P4K-Import.

- **Geometrie der Sternenkarte.** Das Backend hält Positionen, Hindernisse und Sprungverbindungen im Speicher und liest sie nach jeder Änderung neu ein. `travel.geometry.max-age` (Standard 15 Minuten) begrenzt ihr Alter.

- **Sternenkarte (Admin):** Ein Lagerort lässt sich auf ein anderes Sternenkarten-Objekt verschieben:
  Verknüpfe seine Stadt oder Raumstation neu und bestätige den Umzug. Bestände und Schiffe ziehen mit.
  Auf Wunsch wechselt nur die Stadt oder Raumstation, und der Lagerort bleibt, wo er ist.

- **Sternenkarte (Admin):** Bevor ein Lagerort durch eine Verknüpfung eine Stadt oder Raumstation
  übernimmt, fragt das Basetool nach und nennt den Lagerort.

- **Sternenkarte (Admin):** Zeigt die Seite noch den Stand vor einem Umzug, lehnt das Basetool eine
  Änderung an dem Objekt ab und lädt die Liste neu, statt das falsche Objekt zu ändern. Während ein
  Import oder Abgleich läuft, lassen sich Verknüpfungen nicht ändern.

- **Entfernungen und Flugzeiten.** Das Backend berechnet Strecken zwischen Orten der Sternenkarte und die Flugzeit mit einem Quantenantrieb. `travel.time.alignment` (Standard 10 Sekunden) ist der Zuschlag je Sprung für Ausrichten und Kalibrieren.

- **Umwege um Himmelskörper.** Eine Strecke, die durch einen Planeten oder Mond führen würde, geht über den kürzesten Weg aus Quantenzielen daran vorbei.

- **Wege zwischen Sternensystemen.** Das Backend sucht den schnellsten Weg durch die Sprungtunnel, auch an gemiedenen Verbindungen und Systemen vorbei und nicht durch Tunnel, die für das größte Schiff zu klein sind. `travel.time.crossing` (Standard 5 Minuten) ist die Dauer eines Tunnels.

- **Die Sternenkarte ist da**, im Menü unter *Einsatz & Flotte*: Sie zeichnet alle Systeme mit ihren
  Sprungverbindungen, Planeten, Monden und Orten, listet daneben die Orte nach Himmelskörper und passt
  sich an Desktop, Tablet und Handy an.

- Auf der Sternenkarte geht man mit Maus, Finger, Tastatur oder den Knöpfen in Systeme, Planeten und
  Monde hinein und wieder hinaus. Das Sternenfeld im Hintergrund lässt sich im Kartenmenü ausschalten.

- Im Kartenmenü der Sternenkarte wählt man zwischen der Aufsicht und dem Schema, einem Baum ohne
  Entfernungen, in dem auch volle Planeten lesbar bleiben.

- Die Sternenkarte hat eine 3D-Ansicht: Planeten und Monde lassen sich drehen, Orte auf der Rückseite
  nennt die Liste. Sie wird erst geladen, wenn man sie wählt, und braucht WebGL 2.

- Ist auf der Sternenkarte neben einem Planeten, einem Mond oder dem Stern kein Platz, steht der Name
  etwas entfernt, und eine dünne Linie verbindet beide. Beim Bewegen der Karte bleiben die Namen
  der Himmelskörper meist sichtbar.

- Die Sternenkarte hat eine Suche über alle Systeme. Sie findet Orte nach deutschem und englischem
  Namen, UEX-Name und -Code sowie nach ihren Terminals und Läden.

- Ein Ort auf der Sternenkarte zeigt seine Details: Lage, Waffenruhe, Überwachung und Fraktion, seine
  Ausrüstung mit der Herkunft jeder Angabe, die Raffinerieausbeute und die Beschreibung des Spiels.

- Die Orte der Sternenkarte lassen sich nach Art und Ausrüstung filtern. Die Filter gelten für alle
  Systeme, stehen als Chips auf der Karte und werden je Browser gemerkt.

- Die Sternenkarte findet alle Orte, die eine Ware kaufen oder verkaufen oder einen Gegenstand führen,
  den besten Preis zuerst und mit dem Alter des Preises.

- *Nur Orte mit Bestand* zeigt auf der Sternenkarte allein die Orte, an denen eigener Bestand oder
  Bestand der Einheit liegt.

- *Über Hurston* in der Ortsliste zählt, was auf einem Himmelskörper oder in einem System liegt, und
  nennt dort die besten Preise einer Ware. Ein Tipp auf eine Zahl filtert die Karte.

- Der Reiter *Handel* eines Ortes nennt je Warenterminal Verladung, größte Kiste und die Preise mit
  Angebot, Nachfrage und Alter. Ein abgelaufener Preis bleibt gedämpft stehen.

- Der Reiter *Läden* zeigt die Läden eines Ortes und ihre Artikel mit Preis und Alter, durchsuchbar und
  seitenweise geladen. Neu: `starmap.shops.old-after-days` (30) legt fest, ab wann ein Preis als alt gilt.

- Der Reiter *Bestand* zeigt, was an einem Ort liegt: das eigene Lager, Inventar, die eigenen Schiffe
  und Raffinerieaufträge sowie Lager und Aufträge der Einheit. Man sieht dort nur, was auch die
  jeweilige Seite zeigt; ein Link führt gefiltert dorthin.

- Zwei Ebenen im Kartenmenü, *Mein Bestand* und *Bestand der Einheit*, markieren die Orte, Monde und
  Planeten mit Bestand. Neu: `STARMAP_FILTER_BUDGET` (120) begrenzt solche Abfragen je Mitglied und
  Minute.

- Die Adresse der Sternenkarte nennt Ort, Reiter und Filter und lässt sich so als Link teilen; Zurück
  führt zum vorigen Ort.

- Die offene Sternenkarte bleibt aktuell: Preise und Bestand ändern sich an Ort und Stelle, neue
  Kartendaten holt der Knopf *Neue Kartendaten zeigen*. Ein Tipp zählt auch, wenn sich die Liste im
  selben Moment ändert.

- Der Schnellzugriff findet Orte der Sternenkarte, auch über ihre Terminals und Läden (`ort:`), und
  öffnet die Karte dort.

- Hinter Ortsnamen in Lager, Hangar, Inventar, Raffinerie, Aufträgen, Einsätzen, Beschaffung und
  Materialpreisen steht ein Kartensymbol, das den Ort auf der Sternenkarte öffnet. Die Materialseite
  führt zu allen Verkaufs- und Kauforten auf der Karte.

- Sternenkarte: Das Backend misst Entfernung und Flugzeit über 2 bis 10 Messpunkte, auch über
  Systemgrenzen und auf Wunsch um gemiedene Verbindungen herum.

- Neue Umgebungsvariablen `STARMAP_MEASURE_BUDGET` (Standard `60`): Messungen je Mitglied und Minute,
  und `STARMAP_MEASURE_MAX_POINTS` (Standard und Höchstwert `10`): Punkte je Messung.

- **Verwaltung, Sternenkarte:** Für Planeten und Monde lässt sich die Oberfläche einstellen (Gestein, Eis,
  Wüste, Gas, Stadt, gemäßigt, vulkanisch). Die bekannten Planeten und Monde haben schon eine.

- **Release installieren, ohne es zu starten.** `deploy.sh --install-only` richtet eine Version auf dem
  Server vollständig ein und startet nichts. So lassen sich bei einer Wiederherstellung zuerst die
  Datenbanken zurückspielen; bis `deploy.sh --reapply` die Version startet, warten Deploy-Timer und
  Container-Aufräumjob, und `deploy.sh` lehnt jeden anderen Start ab. Nur ein Neustart des Servers
  startet die Dienste trotzdem. Die Anleitung zur Wiederherstellung (`docs/backup.md`) nutzt das, findet
  die passende Version zu einer Sicherung und prüft das Löschregister, bevor sie die Datenbank ersetzt.

- Auf der Sternenkarte misst man Entfernungen: *Messen* oder *Von hier messen* beginnt eine Kette aus
  zwei bis zehn Orten, Lagrange-Punkten oder Himmelskörpern. Karte und Liste zeigen den geflogenen Weg
  je Abschnitt und gesamt, daneben die Luftlinie, wo sie abweicht. Die Kette übersteht ein Neuladen,
  und kein Filter blendet ihre Punkte aus.

- Beim Messen auf der Sternenkarte wählt man ein eigenes Schiff oder einen Schiffstyp und bei Bedarf
  einen anderen Quantenantrieb. Dann steht die Flugzeit ohne Start und Landung dabei.

- *Gemiedenes beachten* führt die Messung um gemiedene Sprungverbindungen und Systeme herum und zeigt
  den Umweg mit der zusätzlichen Zeit.

- Beim Messen auf der Sternenkarte endet der Weg zu einem Planeten oder Mond an der Oberfläche. Aus dem
  Orbit ist das die Höhe. Zu einem Stern gibt es nur die Entfernung.

- **Hangar:** Werkbank- und Bergbau-Speicher eines Schiffs stehen als eigene Angaben neben der
  Fracht. Der Exchange-Katalog `ships` liefert dazu `installedScu`, `craftingScu` und `miningScu`.

- **Loadout-Rechner (Backend):** Das Basetool berechnet auf Anfrage, was ein Loadout ergibt: Schaden je Waffe und gesamt, Raketen, Schilde, Energie, Kühlung, Laderaum sowie Flug-, Quantenflug- und Signaturwerte je Teil. Fehlt zu einem Teil ein Wert, ist die Summe unvollständig und nennt das Teil. Es wird nichts gespeichert.

- **Loadout-Rechner:** Der Schaden pro Sekunde einer Waffe, die eine Abfolge feuert, rechnet mit den Pausen aus den Spieldaten statt mit der Feuerrate eines Schritts. Er bleibt eine Schätzung und fehlt, solange eine Pause fehlt oder null ist.

- **Loadout-Rechner (Backend):** Fest verbaute Teile zählen mit, auch wenn sie kein eigener Gegenstand sind. Teile, die der Export einbaut, aber nicht beschreibt, gelten als ohne Verbrauch; die Summe ist dann als Annahme gekennzeichnet.

- **Loadout-Rechner (Backend):** Der Schaden steht zusätzlich getrennt nach Waffengruppen: was der Pilot abfeuert und jeder Turm mit eigener Bedienung für sich. Ohne eigene Zuordnung gilt eine Vorgabe aus den Spieldaten.

- **Loadout-Rechner:** Als Frachtraum zählt nur der normale Laderaum, nicht der Speicher von Werkbänken und für Bergbau. Baust du ein anderes Frachtmodul ein, bleibt der Wert unvollständig und nennt das Teil, weil die Spieldaten dessen Zweck nicht angeben.

- **Loadouts bearbeiten:** Auf der Loadout-Seite wählst du je Slot ein passendes Teil aus einer durchsuchbaren und sortierbaren Liste, leerst Slots, setzt sie auf Standard zurück und legst Lackierung und Waffenzuordnung fest. Die Werte rechnen sofort mit, gespeichert wird alles zusammen. Hat eine andere Seite das Loadout inzwischen geändert, bleiben deine Änderungen erhalten.

- **Herkunft, Qualität und Notizen im Loadout:** Zu jedem Teil sagst du, wie du es bekommen hast, und bei hergestellten Teilen die Qualität je Rezeptposition; gleiche Slots änderst du mit „Alle ändern" auf einmal. Jeder Slot kann eine private Notiz tragen, und Einträge samt Notiz lassen sich auf einen anderen Slot übertragen.

- **Werte vergleichen und melden:** Die Werte eines Loadouts vergleichst du mit dem Standard-Loadout, einem anderen Loadout desselben Schiffstyps oder demselben Loadout ohne Fertigungsqualität. Der Schaden steht auch je Schütze und Schadensart da. Zeigt das Spiel etwas anderes, meldest du es mit „Wert stimmt nicht"; melden drei Mitglieder dieselbe Abweichung, trägt der Wert den Hinweis „Strittig".

- **Schiff löschen oder umstellen:** Bevor du ein Schiff löschst oder den Hangar leerst, siehst du, wie viele Loadouts mitgehen. Änderst du den Typ eines Schiffs mit Loadouts, sagt dir eine Rückfrage, was mit ihnen passiert.

- **Ausrüstung im Loadout:** Ein Loadout speichert je Slot ein Teil, einen leeren Slot oder das Werksteil und dazu eine Lackierung. Neue und geänderte Teile werden gegen den Slot geprüft, und alles Übrige folgt der Werksausrüstung. Passt ein Teil nach einem Spiel-Update nicht mehr, bleibt es markiert stehen und das Werksteil zählt.

- **Herkunft und Qualität im Loadout:** Zu jedem Teil lässt sich festhalten, ob es gekauft, hergestellt, mit echtem Geld erworben oder erbeutet ist, und bei hergestellten Teilen die Qualität je Rezeptposition. Ein Loadout bucht nichts.

- **Waffenzuordnung im Loadout:** Für jede oberste Waffenhalterung kannst du festlegen, ob der Pilot sie bedient oder ob sie eine eigene Gruppe ist. Punktverteidigung ist immer eine eigene Gruppe.

- **Teile im Loadout umziehen:** Tauschst du ein Teil mit Unter-Slots, wandern die passenden Teile darunter mit. Ein Eintrag lässt sich samt Notiz und allem darunter auf einen anderen Slot übertragen; was dort nicht passt, bleibt und wird genannt.

- **Loadouts folgen ihrem Schiff:** Änderst du den Typ eines Schiffs, bleiben seine Loadouts erhalten und nur die Aktiv-Markierung entfällt. Mit einem gelöschten Schiff gehen auch seine Loadouts; macht eine verbundene Anwendung das Löschen rückgängig, kommen sie ohne die Notizen zurück.

- **Private Notizen im Loadout:** Jeder Slot eines Loadouts kann eine private Notiz tragen, die nur du liest. Sie bleibt, wenn du das Teil tauschst, und geht mit in deinen Datenexport.

- **Loadouts.** Verschwindet ein Schiff aus deinem Hangar, ohne dass du es selbst entfernt hast, und gehen dabei Loadouts verloren, bekommst du eine Meldung mit den Schiffen und der Zahl der Loadouts. Das gilt zum Beispiel für einen Patchwechsel oder einen ausgelaufenen Loaner. Du kannst die Meldung im Profil abschalten.

- **Loadouts im Mitglieder-Hangar (Admin):** Zu jedem Schiff eines Mitglieds steht, wie viele Loadouts es hat und welches aktiv ist. Ein Fenster zeigt sie zum Lesen, mit „Nur Abweichungen vom Standard“ und einem Vergleich mit dem Standard-Loadout. Ein Loadout lässt sich dort löschen und eine Freigabe beenden, das Mitglied wird benachrichtigt. Private Notizen bleiben unsichtbar.

- **Geteilte Loadouts:** Die Ansicht hinter einem Code zeigt je Slot alle Werte des Teils, listet auf Wunsch nur Abweichungen vom Standard und vergleicht die Werte mit dem Standard-Loadout.

- **Loadout-Seite je Schiff:** Eine eigene Seite zeigt das Standard-Loadout und deine Loadouts eines Schiffs mit allen Slots, Teilen und berechneten Werten. Dort legst du Loadouts an, kopierst, benennst und löschst sie und markierst eines als aktiv. Geschätzte und unvollständige Werte sind mit ihrem Grund gekennzeichnet. In „Meine Schiffe" führt jede Zeile dorthin, nennt das aktive Loadout und zeigt „Loadout prüfen", wenn etwas nicht mehr passt.

- Patchwechsel: Die Option „Aktive Loadouts zurücksetzen“ nimmt allen vor der Live-Zeit markierten Loadouts die Aktiv-Markierung (beim Full Wipe voreingestellt). Betroffene Mitglieder bekommen eine Mitteilung, die Loadouts bleiben erhalten.

- Administratoren können ein Mitglied für das Teilen per Code sperren. Die Sperre beendet alle geteilten Loadouts und Routen; das Mitglied wird über Sperre und Aufhebung benachrichtigt.

- Loadouts lassen sich im Editor per Code teilen. Wer den Code hat, sieht das Loadout immer im aktuellen Stand, ohne Name des Besitzers, Herkunft, Qualitäten und Notizen, kann es mit dem Standard-Loadout oder einem eigenen Loadout desselben Schiffstyps vergleichen und auf ein eigenes Schiff übernehmen. Die Freigabe endet, wenn der Besitzer sie beendet, das Loadout, sein Schiff oder das Konto gelöscht oder der Schiffstyp geändert wird.

- Ein geteiltes Loadout lässt sich melden. Geschlossene Meldungen werden nach 90 Tagen gelöscht (`APP_LOADOUTS_REPORT_RETENTION_MAX_AGE`, höchstens `APP_LOADOUTS_REPORTS_PER_HOUR` Meldungen je Stunde und Mitglied).

- Neue Admin-Seite „Loadout-Meldungen“: gemeldete Loadouts, gemeldete Werte und Teilen-Sperren an einem Ort.

- **Code öffnen:** „Meine Schiffe“ und die Seite „Signal verloren“ nehmen einen Code entgegen und öffnen das geteilte Loadout.

- **Veraltete Loadouts:** Loadouts mit Teilen oder einer Lackierung, die nach einem Import der Spieldaten nicht mehr passen, und mit Qualitäten eines geänderten Rezepts sind markiert, ebenso ihr Schiff. Betroffene Mitglieder bekommen je Import höchstens eine Mitteilung, die sich stummschalten lässt.

- **Loadouts der Einheit:** Wer in der Einheit eines Schiffs Offiziersrechte hat, liest dessen aktives Loadout mit Teilen, Qualitäten und Werten. Name, Notizen, Herkunft und Erkul-Link bleiben beim Besitzer.

- **Loadouts für Hangar-Schiffe:** Je Schiff lassen sich bis zu zehn Loadouts mit eigenem Namen und einem Link zu erkul.games anlegen, kopieren und löschen, und eines davon lässt sich als aktiv markieren. Datenexport, Personensuche und Datenschutzerklärung nennen sie, und das Audit-Protokoll hat dafür den Reiter „Loadouts“.

- **Monitoring.** Das Dashboard „Loadouts" zeigt Dauer und Fehler des Loadout-Rechners, die Loadouts nach Zustand und die Teilen-Codes. Fünf Warnungen melden einen langsamen oder fehlerhaften Rechner, Meldungen, die zu lange offen bleiben, Schiffswaffen mit mehreren Feuermodi und unbekannte Slot-Typen aus dem P4K-Import.

- Hangar: Wer ein Loadout löscht, das für noch laufende oder geplante Einsätze gewählt ist, sieht diese Einsätze vorher
  in der Rückfrage. Dort zählt danach wieder das aktive Loadout.

- **Loadouts im Einsatz:** Leitung und Teilnehmer sehen bis zum Ende des Einsatzes im neuen Tab „Loadouts“ und in der Crew-Planung, was die zugeteilten Schiffe leisten. Ein Klick öffnet Teile, Qualitäten und Werte.

- **Mein Loadout für diesen Einsatz:** Der Besitzer eines zugeteilten Schiffs wählt an dessen Einheit, welches Loadout im Einsatz zählt. Name, Notizen und Herkunft sieht nur er selbst.

- **P4K-Import.** Mit „neue Items und Schiffe anlegen" legt der Import jetzt auch benannte
  Schiffsmodule an, die in einen Slot eines Spielerschiffs passen, etwa die Frachtmodule der
  Retaliator.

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

- **Handelsrouten: Flugansicht.** Eine laufende Route lässt sich auf der Routenseite als Vollbild öffnen: Stopp
  oder Weg, Umwege und die nächsten Stopps, auf jedem deiner Geräte auf demselben Stand. Ladeaufträge hakst du
  mit einem Tipp ab; weichen Menge oder Preis ab, plant das Basetool den Rest neu und zeigt, was sich ändert.
  Hat sich die Ausrüstung eines Schiffs geändert, übernimmst du die neuen Werte auf Wunsch.

- **Handelsrouten: Losfliegen.** Jede gezeigte Route – gerechnet, gespeichert, geteilt oder aus der Einheit –
  startet mit „Losfliegen“ einen Flug. Solange er läuft, steht er auf jeder Seite unter der Kopfzeile, mit
  „Fortsetzen“ zurück in die Flugansicht.

- **Handelsrouten: Meine Flüge.** Beendete Flüge stehen 90 Tage lang im neuen Tab der Seite „Routen“ und sind nur
  für dich sichtbar. Du kannst sie ansehen, mit aktuellen Preisen nochmal fliegen, als Route speichern oder löschen.

- **Handelsrouten: Route anpassen.** Während des Flugs lassen sich alle Stopps nach dem aktuellen verschieben,
  entfernen, einfügen und festhalten. „Rückgängig“ und „Wiederholen“ gelten auf jedem deiner Geräte, bis du den
  nächsten Ladeauftrag abhakst.

- **Handelsrouten: Weiterfliegen.** Am letzten Stopp hängst du den nächsten an oder schließt die Route ab. Das Ende
  zeigt den Verdienst neben dem Plan vom Start, und „Ab hier weiterbauen“ beginnt dort die nächste Route.

- **Handelsrouten: Geflogene Route speichern.** Unter „Route anpassen“ lässt sich die Route des Flugs in die
  gespeicherte oder die Einheitsroute zurückschreiben, aus der er gestartet ist, oder als neue speichern.

- **Handelsrouten: Einsatzflug.** Im Tab „Routen“ eines Einsatzes fliegt die Flotte ihre Route gemeinsam: Jeder
  hakt seine Ladeaufträge ab, alle sehen denselben Stand, und wer den Einsatz sehen darf, schaut live zu oder
  fliegt die Route als eigene Kopie.

- **Handelsrouten (Betrieb).** Route-Berechnungen laufen als Jobs über das gemeinsame Redis. Vor dem Update muss dessen Zugriffsliste neu erzeugt und geladen werden; abschalten lässt sich das Redis für Routen mit `APP_TRADEROUTE_JOBS_REDIS_ENABLED`. Das Backend wartet auf eine Antwort von Redis höchstens 2 Sekunden (`SPRING_DATA_REDIS_TIMEOUT`, `SPRING_DATA_REDIS_CONNECT_TIMEOUT`).

- **Handel.** Preis-Übersicht und Profitberechnung lassen sich nach einer Material-Kategorie
  filtern; Unterkategorien zählen mit. Die Profitberechnung gruppiert ihre Ergebnisse nach
  Kategorie, abschaltbar über „Nach Kategorie gruppieren". Beides merkt sich der Browser.

- **Handelsrouten speichern.** Ein Mitglied kann bis zu 50 berechnete Routen mit Name und Notiz
  speichern, umbenennen, durch eine neue Berechnung ersetzen und löschen.

- **Gespeicherte Handelsrouten öffnen.** Eine gespeicherte Route wird mit den
  heutigen Preisen neu gerechnet. Die Antwort stellt Gewinn, Dauer und Preise alt neben neu und
  nennt, was nicht mehr geht: ausverkauft, keine Nachfrage, Terminal oder Hangarschiff weg.

- **Handelsrouten teilen.** Eine berechnete oder gespeicherte Route lässt sich per
  Code teilen. Geteilt wird eine feste Kopie: Schiffe reisen als Typ mit ihrem Laderaum und Antrieb
  mit, nie als dein Hangarschiff. Wer den Code öffnet, rechnet die Route mit heutigen Preisen und den
  eigenen Haltezeiten neu. Du kannst jeden Code jederzeit widerrufen.

- **Stopps bewerten.** Mitglieder melden, wie gefährlich ein Ort ist, wie fehlerhaft
  ein Terminal arbeitet und ob eine Ware wirklich da war. Alle sehen nur die Zusammenfassung, nie
  wer gemeldet hat. Routensuchen können Stopps nach diesen Werten ausschließen, sobald genug
  Mitglieder gemeldet haben. Alte Meldungen verlieren an Gewicht und fallen dann weg.

- **Handelsrouten einschalten.** Unter *Administration → Betrieb → Handelsrouten* schaltest du den
  Routenplaner ein und aus und siehst, wann die Jobs für Preise, Entfernungen und Sprungpunkte
  zuletzt liefen und wann abgelaufene Bewertungen und Flüge aufgeräumt wurden. Nach dem Update ist er
  aus. Schaltet ein anderer Admin um, zeigt es die offene Seite von selbst
  (Administration).

- **Audit-Log.** Handelsrouten haben einen eigenen Bereich mit Filter und Export.

- **Handelsrouten.** Der neue Routenplaner unter Handel sucht für bis zu zehn Schiffe die beste
  Route mit bis zu zehn Stopps, nach Gewinn pro Stunde, höchstem Gewinn oder kürzester Dauer, und
  zeigt Fracht, Preise, Flugzeiten und Umwege je Stopp.

- **Handelsrouten.** Berechnete Routen lassen sich speichern, umbenennen und über einen Code oder
  Link teilen. Beim Öffnen zeigt die Seite, was sich seit dem Speichern geändert hat. Das
  Startkapital reist weder beim Teilen noch in einen Einsatz mit. Wem ein Admin das Teilen gesperrt
  hat, dem sagt es der Dialog.

- **Handelsrouten in Einheiten.** Mitglieder legen Routen in die Liste ihrer Einheit. Offiziere und
  Einsatzleiter pflegen alle Einträge, jedes Mitglied seine eigenen.

- **Handelsrouten in Einsätzen.** Ein Einsatz hat einen Tab „Routen“ für bis zu zehn Routen mit
  eigener Flotte und eigenen Stoppzeiten. Der gespeicherte Plan ist das Briefing; ändert er sich,
  bekommt die Flotte eine Benachrichtigung. Nach dem Einsatz zeigen die Routen weiter den Plan von
  damals. Die Operation zeigt die Routen ihrer Einsätze.

- **Handelsrouten.** Fliegt ein Hangar-Schiff mit einem Loadout, sagt die Route, wenn das gewählte
  Loadout fehlt, wenn ein Werksteil einspringt und wenn Antrieb oder Frachtraum geschätzt sind.

- **Handelsrouten: Preisspannen.** Zu jedem Rohstoffpreis liest das Basetool etwa alle sechs Stunden bei UEX, zwischen
  welchen Preisen er im letzten Monat lag, und hält die stündlich gelesenen Preise 30 Tage lang fest. Nach einem Patch
  beginnt beides neu. Neue Einstellungen für den Betrieb: `traderoute.price-ranges.*`.

- **Handelsrouten.** Ein vom Plan abweichender Preis kann beim Verlassen des Stopps oder beim Abschließen des
  Flugs am letzten Stopp die gemeinsame Preisspanne erweitern. Er zählt anonym für 30 Tage, wenn er höchstens
  25 % vom zuletzt gemeldeten Preis abweicht.

- **Monitoring der Handelsrouten.** Neues Grafana-Dashboard „Trade routes“, Kennzahlen zu
  Routen-Jobs, Datenalter und Preisen sowie vier Alarme, die nur bei eingeschaltetem Routenplaner
  auslösen (Betrieb).

- **Handelsrouten: Sicherheitsaufschlag.** Die Suche plant jede Route vorsichtig: Der Einkauf kostet 5 % mehr und der
  Verkauf bringt 5 % weniger als erwartet. Danach wählt und sortiert sie, und das Startkapital reicht auch dann.
  Du stellst den Aufschlag unter „Daten & Bewertungen“ von 0 bis 25 % ein und siehst beide Gewinne nebeneinander.
  Jeder Stopp zeigt den erwarteten, den zuletzt gemeldeten und den vorsichtigen Preis und, wo bekannt, die Schwankung.
  Die Datenauskunft nennt zu jeder gespeicherten Route beide Gewinne.

- **Handelsrouten: Durchschnittspreis.** Routen rechnen mit dem Durchschnittspreis von UEX statt mit dem letzten
  gemeldeten Preis. Nach einem Patch zählt überall im Basetool der letzte Preis, bis ein neuer gemeldet ist.

- **Verbundene Anwendungen: Sicherheitsaufschlag und Preisspannen.** Eine Anwendung, die Handelsrouten rechnet, kann den
  Aufschlag wählen und bekommt zu jeder Route auch den vorsichtigen Gewinn und zu jedem Preis die Spanne.

- Gespeicherte Routen, Einheitsrouten und Einsatzrouten lassen sich auf der Sternenkarte öffnen. Sie
  zeigt die Stopps mit Nummern, den geflogenen Weg, Warnungen und eine Kurzliste. *Route schließen*
  beendet die Ansicht, *Zur Route* führt zurück.

- Hinter den Ortsnamen der Routen- und Bewertungsseiten führt das Kartensymbol zum Ort auf der Sternenkarte.

- Berechnete und geteilte Routen öffnen sich mit *Auf der Sternenkarte* so, wie die Seite sie zeigt, auch
  mit Bearbeitungen. Auf der Karte wechselt man zwischen Alternativen oder den Routen eines Einsatzes.

- Der eigene Flug und der laufende Flug einer Einsatzroute lassen sich mit *Auf der Sternenkarte* auf der
  Karte verfolgen: Geflogene Etappen sind gedämpft, ein Schiff steht am aktuellen Stopp oder auf der
  aktuellen Etappe. Die Flugansicht zeigt dazu kleine Karten.

- *Angekommen*, *Zurück* und *Stopp erledigt* gibt es im Flug auch auf der Sternenkarte, bei einer
  Einsatzroute für die Crews und die Leitung. Sind noch Ladeaufträge offen, öffnet sich die Flugansicht
  über der Karte.

- Neben jeder Route zeigt eine kleine Sternenkarte den Weg: im Ergebnis des Routenplaners, auf der Seite
  einer Route und im Plan einer Einsatzroute, mit einem Feld je Sternensystem. Ein Klick öffnet die
  Sternenkarte dort mit der Route.

- Die Ortsdetails der Sternenkarte zeigen die Bewertungen der Mitglieder: die Gefahr am Ort und unter
  *Handel* Bugs und Verfügbarkeit. *Melden* und der Link zur Seite des Ortes stehen direkt dabei.

- **Verbundene Anwendungen: Steckplätze im Katalog.** Eine Anwendung erfährt aus dem Katalog der Schiffe und Teile, welche Anschlüsse ein Loadout als Steckplatz anbietet und welcher Art sie sind.

- **Verbundene Anwendungen: Rechte für Loadouts.** Eine Anwendung kann vier neue Rechte beantragen: deine Loadouts lesen, sie ändern, deine privaten Notizen dazu lesen und ändern und Loadouts per Freigabecode teilen. Noch hat keine Anwendung eines davon.

- **Datenaustausch: deine Loadouts.** Eine verbundene Anwendung mit der Berechtigung, deine Loadouts zu
  lesen, erhält sie mit Slots, Lackierung und Waffenzuordnung und erfährt, welche Teile nach einem Patch
  nicht mehr passen. Deine privaten Notizen und der Teilen-Code brauchen eigene Berechtigungen.

- **Datenaustausch: Loadouts ändern.** Eine verbundene Anwendung mit der Berechtigung, deine Loadouts zu
  ändern, legt sie an, ändert einzelne Slots, setzt das aktive und löscht sie. Unter „Verbundene
  Anwendungen" siehst du jede Änderung und kannst sie rückgängig machen; löscht sie viele Loadouts auf
  einmal, fragt das Basetool dich vorher.

- **Datenaustausch: private Notizen zu Loadouts.** Eine verbundene Anwendung mit der Berechtigung für
  deine privaten Notizen liest, schreibt und löscht sie. Löscht sie viele auf einmal, fragt das Basetool
  dich vorher; rückgängig machen lässt sich eine geänderte oder gelöschte Notiz nicht.

- **Datenaustausch: Loadouts teilen.** Eine verbundene Anwendung mit der Berechtigung zum Teilen startet und
  beendet die Freigabe deiner Loadouts, öffnet Freigabe-Codes und übernimmt ein geteiltes Loadout auf dein
  Schiff. Unter „Verbundene Anwendungen" siehst du, wie viele Freigaben sie gestartet hat; machst du ihre
  Änderungen rückgängig, enden sie. Ein Loadout, das du selbst geteilt oder für einen offenen Einsatz
  gewählt hast, bleibt dabei stehen.

- **Verbundene Anwendungen: Handelsrouten mit deinen Loadouts.** Darf eine Anwendung deine Loadouts lesen,
  rechnet sie Routen mit dem aktiven, dem Standard- oder einem gespeicherten Loadout und öffnet auch Routen
  und Flüge, in denen eines zählt. Ohne dieses Recht gilt weiter das Standard-Loadout.

- **Katalog.** Bei Gegenständen, Materialien, Schiffen und Blaupausen siehst du, welche Angaben
  korrigiert wurden. Klappe den Hinweis auf, um Feld, ursprünglichen Wert, Quelle und Grund zu sehen.

- **Blueprints.** Unter „Meine Blueprints“ und „Blueprint-Verfügbarkeit“ kannst du die Suche auf eine Kategorie wie Visiere, Waffen, Werkzeuge oder Quantenantriebe eingrenzen.

### Changed

- **Lagerort-Vorschläge.** Die Sternenkarten-Verwaltung schlägt jetzt auch Lagerorte vor, die das
  Spiel in der Sternenkarte versteckt, etwa die Onyx Facilities; sie tragen den Hinweis „in der
  Sternenkarte versteckt“ und lassen sich wie jeder Vorschlag anlegen. Lager innerhalb eines anderen
  Ortes mit eigenem Lager (Kliniken, Krankenhäuser) werden nicht mehr vorgeschlagen.

- **P4K-Import.** Die Importliste zeigt den Build jeder Vorschau und markiert einen, der schon
  angewendet oder älter als der angewendete ist. Das Anwenden läuft jetzt über einen Dialog; den
  bereits angewendeten Build wendet er nur mit dem Haken „Gleichen Build trotzdem erneut anwenden“
  erneut an, einen älteren gar nicht.

- **Materialien.** Ressourcengruppe und raffiniertes Material eines Materials aus den Spieldaten sind
  in der Materialverwaltung nur noch lesbar; „Korrigieren“ öffnet dafür eine P4K-Korrektur. Die
  bisherigen manuellen Übersteuerungen wurden in Korrekturen übernommen, und die Zuweisung einer
  Ressourcengruppe im P4K-Review legt ebenfalls eine Korrektur an.

- **Abhängigkeiten.** Spring Boot 4.2.1, Flyway 13.15, Playwright 1.66, Error Prone 2.54,
  Node.js 26.15.1 sowie neu gebaute Basis-Images für Keycloak, den Edge-Proxy und die Prüfwerkzeuge.
  Keine Änderung an Oberfläche oder Konfiguration.

- Katalog-Exchange: Ein `resolve` von Blaupausen, Materialien oder Schiffstypen zählt jetzt wie der von Items gegen das tägliche Übertragungslimit seiner Katalogdomäne – je angefangene 500 Referenzen eine Übertragung.

- **Lagerorte.** Eine neue UEX-Stadt oder -Raumstation bekommt nicht mehr von selbst einen Lagerort.
  Sie steht in der Sternenkarten-Verwaltung als Vorschlag, auch ohne Spielerlager im Spiel, und wird
  zum Lagerort, sobald ein Admin sie bestätigt. Den gepflegten Namen eines Lagerorts ändert UEX nicht
  mehr; die Orte-Verwaltung zeigt einen abweichenden UEX-Namen daneben.

- **Lagerorte:** Kommt die UEX-Stadt oder -Raumstation erst später zu einem Lagerort oder ersetzt UEX
  sie durch einen neuen Eintrag, übernimmt der Lagerort sie samt ihrer Raffinerie.

- Sternenkarte (Admin): Die Verknüpfung einer Stadt oder Raumstation mit Lagerort bleibt bei jedem
  P4K-Import bestehen und lässt sich nicht mehr lösen; würde der Import sie ändern, entsteht ein
  Prüffall.

- **Lagerorte:** Ein Lagerort und sein Ort auf der Starmap sind jetzt derselbe Eintrag. Bestände,
  Schiffe und Raffinerieaufträge bleiben an ihrem Ort. Lässt sich ein Lagerort beim Update keinem
  Ort eindeutig zuordnen, startet das Backend nicht und nennt die betroffenen Einträge.

- **P4K-Import:** Bekommt eine Stadt oder Raumstation im Spiel eine neue Kennung, folgt ihr Lagerort
  automatisch. Bestände, Schiffe und Aufträge bleiben an ihrem Ort. Steht nicht zweifelsfrei fest,
  welches neue Objekt es ist, bleibt alles, wie es war, und der Import legt einen Prüffall an.
  Das gilt auch, wenn der Mengenschutz den Import zurückhält, in dem die neue Kennung zuerst steht.

- **P4K-Import:** Verschwindet der Ort eines Lagerorts aus dem Spiel, entsteht dafür ein eigener Prüffall,
  auch wenn ein Admin den Lagerort ohne Spielerlager schon behalten hatte.

- **Quantenantrieb einer Handelsroute.** Eine Routenanfrage lehnt einen gewählten Antrieb ab, der nicht in das Schiff passt. Fehlen dem Werksantrieb Werte, rechnet das Backend mit dem Median seiner Größe und kennzeichnet das als Schätzung.

- **Datensicherung.** Die verschlüsselten Sicherungen liegen jetzt auf einem eigenen Server des
  Betreibers, der vom Tool aus kein Löschen zulässt. Abgelaufene Sicherungen entfernt er selbst; die
  Datenschutzerklärung (Abschnitt 17) nennt die neuen Fristen, eine gelöschte Angabe bleibt weiterhin
  höchstens etwa sechs Monate in Sicherungen.

- **P4K-Import.** Der Bericht führt die üblichen Kennwörter der Anschlüsse nicht mehr auf, sondern nur
  noch unbekannte.

- **Handelsrouten: Umweg nach Zeit.** Steht ein Planet oder Mond im Weg, nimmt die Route mit bekanntem Schiff den schnellsten Weg seines Antriebs statt des kürzesten. Ohne Schiff bleibt es der kürzeste.

- **Handelsrouten: ausgemusterte Quantenantriebe** lassen sich nicht mehr wählen. Steckt einer in einem gespeicherten
  Loadout, zählt der Serienantrieb, und das Ergebnis weist darauf hin.

- **Fankit-Hinweis.** Der Markenhinweis von Cloud Imperium steht nur noch einmal da. Das Logo „Made By
  The Community“ steht jetzt neben dem Absatz und ist so hoch wie er; auf dem Handy steht es oben
  neben dem Text.

- Die Admin-Seite *Sternenkarte* heißt jetzt *Sternenkarte verwalten*.

- Läden, die nicht mit UEX verknüpft sind, heißen auf der Artikelseite jetzt lesbar:
  „TammanyAndSons" statt „TammanyAndSons_Lorville".

- **Deploy-Fehlermeldungen treffen genauer.** Lässt sich das Keycloak-Image einer Version einmal nicht
  abfragen, wartet `deploy.sh` und meldet erst nach 15 Minuten einen Fehler. Die Meldung endet von selbst,
  sobald die laufende Version wieder in Ordnung ist; der Fehler einer anderen Version bleibt gemeldet.
  `deploy.sh --reapply` endet mit einem Fehler, wenn gerade ein anderer Lauf aktiv ist.

- **Schalter im Seitenkopf.** Eingeschaltete Knöpfe wie *Bearbeiten* bei einer Mission oder *Als
  Startseite* sind jetzt deutlich hervorgehoben. *Als Startseite*, der Stern und *Admin-Modus* heißen
  ein- und ausgeschaltet gleich.

- **Alle Seiten:** In niedrigen Fenstern, zum Beispiel auf einem quer gehaltenen Handy, scrollt die
  Fußzeile mit der Seite, statt unten Platz zu belegen. Auf der Sternenkarte sind Karte, Knöpfe und
  Ortsliste dort sofort ganz zu sehen.

- **P4K-Import.** Der Import liest nur noch den Basetool-Katalog von p4kx 0.5.7 oder neuer; ältere
  Exporte lehnt die Prüfung ab. Der Teil des Katalogs im Speicher darf jetzt 512.000.000 Byte
  umfassen (`krt.p4k-import.held-limit-bytes`).

- **Baupläne.** Ändert die Qualität der Zutaten die Feuerrate einer Schiffswaffe, tragen die Feuerrate
  und die daraus berechnete DPS jetzt die Marke „geschätzt" mit der Annahme dahinter. Die Zahlen
  selbst bleiben gleich.

- **Loadout-Slots.** Schild, Kühler, Kraftwerk, Radar, Quantenantrieb und Flugsteuerung erscheinen
  jetzt auch dann als Slot eines Schiffs, wenn die Spieldaten sie als verborgen führen.

- **Baupläne.** Waffen, die eine Abfolge feuern, zeigen jetzt die „DPS der Abfolge" mit den Pausen aus
  den Spieldaten, also denselben Wert wie der Loadout-Rechner. Sie ist als „geschätzt" markiert und
  fehlt, solange eine Pause fehlt oder ein Schritt eine Salve feuert.

- **Materialpreise vollständiger.** Die Preislisten zeigen ein Terminal auch dann, wenn dort eine
  Ware gehandelt wird, UEX aber gerade keinen Preis nennt. Bisher erschien so ein Terminal nur bei
  leerem Lager.

- **Materialpreise jede Stunde.** Das Basetool holt die Rohstoffpreise jetzt stündlich von UEX statt
  einmal am Tag. `traderoute.prices.interval` stellt den Abstand ein (Betrieb).

- **Seite nicht gefunden.** Eine Adresse, die es nicht gibt, zeigt als Titel „Signal verloren“ statt
  „Systemstörung“ (Fehlerseite).

- **Materialpreise: UEX-Durchschnitt statt letzter Meldung.** Gewinnberechnung, geschätzter Verkaufswert in „Mein Lager",
  die Kennzahlen der Materialseite und die Karten der Materialliste rechnen je Terminal mit dem Durchschnittspreis von UEX.
  Fehlt er, zählt der letzte gemeldete Preis. Die Preistabelle der Materialseite zeigt weiter den letzten gemeldeten Preis.

- **Preis-Übersicht: Durchschnittspreis in den Zellen.** Auch der Ring für den besten Preis und die Spanne folgen ihm. Den
  letzten gemeldeten Preis nennt ein Hinweis an der Zelle, auch per Tastatur (Pfeiltasten) erreichbar.

- **Karte: Warenfilter nach Durchschnittspreis.** Die Ortsliste und „Beste Preise“ eines Gebiets ordnen nach dem
  Durchschnittspreis von UEX. Weicht der letzte gemeldete Preis ab, steht er mit seinem Alter darunter.

- **Verbundene Anwendungen:** Die Rückfrage vor dem Zurücknehmen ist kürzer: zwei Sätze und eine Liste mit vier Punkten statt eines langen Absatzes. Das gilt auch für die Rücknahme bei allen Mitgliedern in der Administration.

- **Freigabe von 1.31.0.** Das Betriebsteam kann einen nachweislich inaktiven Testserver gesondert
  ausnehmen. Die Prüfung der Skripte auf dem Produktionsserver bleibt Pflicht.

- **Loadout-Editor.** Beim Wechsel eines Bauteils berechnet der Editor die Schiffswerte mit weniger
  Datenbankabfragen. Ausrüstung und Spielversion stammen aus demselben Datenstand.

### Deprecated

- **Verbundene Anwendungen: Katalog-Scopes für Auflösung und Lagerorte.** `catalog/locations`
  verlangt `exchange.catalog.starmap.read`, `catalog/resolve` den Lese-Scope der Katalogdomäne
  seiner `kind`. Bis zum Ende der Übergangsfrist (`BASETOOL_EXCHANGE_SCOPE_TRANSITION_END`,
  Standard 90 Tage) reicht weiter jeder Exchange-Scope; jede solche Nutzung wird je Client gezählt
  und im Service-Dokument als Deprecation mit Enddatum angekündigt, danach folgt
  `403 SCOPE_MISSING`.

### Fixed

- **SC-Wiki-Abgleich der Schiffe.** Eine Edition, die das SC Wiki neben ihrem Basisschiff führt und
  die nur über den UEX-Alias ihres Klassennamens auf den Schiffstyp der Basis zeigt (S-65 Stingray
  BALLISTIC), gilt jetzt als von der Basis abgedeckt. Der Abgleich bleibt dadurch vollständig, statt
  jeden Lauf als unvollständig abzubrechen.

- **P4K-Import.** FireStorm Kinetics, MaxOx, Preacher Armament und Trident Attack Systems verlieren
  beim nächsten Anwenden die von Aegis Dynamics geliehene Beschreibung und den deutschen Namen; ein
  abweichender, selbst gepflegter Text bleibt. Bestätigt als P4K-Wert wird bei ihnen nur noch das
  Kürzel.

- **Suchfelder.** Eine Such-Auswahl für Material, Item oder Ort zeigt nur noch die Treffer des
  zuletzt eingegebenen Begriffs. Eine verspätete Antwort auf eine frühere Suche ersetzt die Liste
  nicht mehr, sodass ein Klick auf einen Treffer nicht mehr verloren geht.

- **Sternenkarte (Verwaltung):** Wird ein Lagerort umbenannt, ausgeblendet oder gelöscht, aktualisiert sich die Seite jetzt auch bei anderen Admins von selbst.

- **Ladebalken:** Einsätze, Operationen und Raffinerie-Aufträge zeigen ihren Ladebalken wieder,
  während eine Liste neu lädt.

- **Bank, Anfrage bestätigen:** Halter und Ziel-Halter erscheinen nur noch, wenn die Anfrage sie
  nennt; leere Zeilen und Hinweise, die gerade nicht gelten, sind ausgeblendet.

- **Anmeldung mit Discord.** Auf der Seite „Diese Seite ist nicht mehr gültig“ führt der
  Sprachwechsel jetzt zur Anmeldung in der gewählten Sprache. Nach einem bereits benutzten
  Discord-Link endete er bisher auf einer Fehlerseite.

- **Hangar, Mein Inventar, Raffinerie, Handelspartner, Schiffsdaten und die Verwaltung der Materialien
  und Lagerorte:** Eine Suche mit `+` bleibt beim Blättern und beim Wechsel der Seitengröße erhalten.

- **Hangar:** „Home-Location für alle setzen" nennt auch bei gefilterter Liste die Zahl aller
  Schiffe, die es verschiebt. Ein Filter ohne Treffer sperrt die Aktion und „Hangar leeren" nicht mehr.

- **P4K-Import.** Platzhalter aus den Spieldateien wie „$%/3.0_N/A“ oder „TRANSLATION NOT FOUND“
  gelten nicht mehr als Text; bereits gespeicherte Beschreibungen dieser Art werden entfernt.

- **P4K-Import.** Die Vorschau meldet unbekannte Steckplatz-Werte auch bei Schiffen, die erst der
  Import anlegt.

- **P4K-Import.** Die Vorschau meldet unvollständig gelesene Loadouts auch bei Schiffen, die erst der
  Import anlegt.

- **P4K-Import.** Fehlt eine Werteliste im Export oder ist sie leer, entfernt der Import die
  gespeicherten Werte nicht mehr, sondern meldet das in Vorschau und Bericht. Fallen mehr als 5 %
  einer Werteliste weg, muss man das beim Übernehmen bestätigen.

- **Einsatzfrequenzen.** Auch für die festen Frequenztypen prüft der Server jetzt den Wertebereich von
  0 bis 999,99 mit höchstens zwei Nachkommastellen, wie bereits bei den eigenen Frequenzen.

- **P4K-Import.** Einen Wert, den p4kx nicht lesen konnte, löscht der Import nicht mehr: Der
  gespeicherte Wert bleibt, und Vorschau und Bericht nennen ihn. Das gilt für Sternenkarte, Items,
  Feuermodi, Frachtgitter und Standardmontagen.

- **P4K-Import.** Einen Katalog mit dem Zeichen `\u0000` in einem Text lehnt der Upload mit einer
  klaren Meldung ab, statt mitten im Import abzubrechen.

- **Handelsrouten: Orte ohne eigene Position.** Zwei Außenposten, von denen nur der Mond bekannt ist, gelten nicht mehr als derselbe Ort. Eine Position, die vom Himmelskörper stammt, macht die Strecke zur Schätzung.

- **Mein Ruf.** Nach der Auswahl einer Rufstufe wartet die Ansicht nicht mehr auf den nächsten
  Mausklick, bis sie sich aktualisiert und das Speichern bestätigt. Das gilt auch für andere Listen,
  die sich nach einer Auswahl im Dropdown neu laden.

- **Mein Ruf: Rufstufen in der richtigen Reihenfolge.** Bei Wikelo Emporium standen die Stufen
  verkehrt herum, sodass „New Customer“ als höchste Stufe erschien. Auswahl, Stufenanzeige und der
  Filter unter „Org-Einheit“ beginnen jetzt mit der niedrigsten Stufe, ebenso die Leitern im
  Exchange-Katalog `factions`; eingetragene Stände bleiben erhalten.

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

- **P4K-Import.** Kann p4kx nicht lesen, zu welchem Datensatz eine Zeile gehört, entfernt der Import
  nichts, was diese Zeile genannt haben könnte. Vorschau und Bericht nennen die Liste und die Anzahl
  solcher Zeilen.

- **P4K-Import.** Item-Werte, Feuermodi, Item-Fakten, Standardmontagen und Anschlüsse entfernt der
  Import erst nach Bestätigung, wenn mehr als 5 % einer Werteliste wegfallen; Vorschau und Bericht
  zeigen das wie bei den übrigen Wertelisten.

- **P4K-Import.** Hat der Import Einträge zurückgehalten, weil mehr als 5 % wegfallen würden, bleibt
  es beim erneuten Anwenden derselben Datei dabei. Bisher zählten die inzwischen neu angelegten
  Einträge mit, und der zweite Lauf konnte ohne Bestätigung entfernen. Das endet erst mit der
  Bestätigung oder mit einem Import, der alle Einträge beurteilen konnte; Bericht und Dialog zeigen
  es an. Die Bestätigung gilt nur für das, was die Vorschau genannt hat, nur bis zu der gezeigten
  Anzahl und nur, solange seit dieser Vorschau kein Import angewendet wurde.

- **Spielkatalog.** Ein Wert, den der aktuelle Export nicht bestätigt, gilt nicht mehr als
  unverschlüsselt belegt und fehlt im öffentlichen Katalog, bis ein Import ihn wieder bestätigt.

- **SC-Wiki-Sync.** Platzhalter aus den Spieldateien wie „TRANSLATION NOT FOUND“ schreibt auch der
  Wiki-Sync nicht mehr als Beschreibung. Fehlt im Wiki die deutsche Beschreibung eines Schiffs,
  bleibt die gespeicherte erhalten. „PLACEHOLDER“, „PH“ und „TBD“ werden kein Item-Name mehr.

- **P4K-Import.** Einen Wert, den p4kx nicht lesen konnte, behält der Import jetzt auch bei Aufträgen,
  Shops, Lackierungen, Fraktionen, Ruf, Blueprint-Pools, Ressourcentypen und Blueprints und nennt
  ihn in Vorschau und Bericht, ebenso bei Schiffswerten. Solange kein Import ihn bestätigt, fehlt er
  im öffentlichen Katalog.

- **P4K-Import.** Würde ein Import mehr als 5 % der gespeicherten Loadouts, Shop-Sortimente,
  Lackierungen je Schiff oder Schiffsvarianten entfernen, braucht das jetzt den Haken „Markierung
  trotzdem anwenden“, wie bei den Item-Werten. Vorschau und Bericht nennen die Zahl.

- **P4K-Import.** Hat ein Datensatz keine lesbare GUID oder keinen lesbaren Klassennamen,
  markiert der Import in dieser Art nichts mehr als entfernt. Items, Schiffe und Loadouts, die ein
  unvollständiger Export nicht nennt, fehlen im öffentlichen Katalog, bis ein Import sie wieder
  bestätigt.

- **P4K-Import.** Kann p4kx eine Zutat eines Blueprints nicht lesen, behält der Import das ganze
  Rezept und die Rückgabe beim Zerlegen und meldet beides, statt die Zutat wegzulassen. Liefert eine
  Korrektur den fehlenden Wert, übernimmt der Import das Rezept; fehlt noch ein weiterer, öffnet die
  Korrektur einen Prüffall. Ein so ergänztes Rezept steht nicht im öffentlichen Katalog.

- **P4K-Import.** Kennt der Import eine Zutaten-Art eines Rezepts noch nicht, behält er das
  gespeicherte Rezept und nennt den Blueprint im Bericht. Ein neuer Blueprint bleibt dann ohne Rezept.

- **P4K-Import.** Ein unbrauchbarer Wert in einer Liste, einem Loadout, den Item-Werten, der
  Versicherung eines Schiffs oder den RSI-Store-Daten, ein zu langer Text oder eine unbrauchbare Zahl
  bricht den Import nicht mehr ab und ersetzt nichts: Der gespeicherte Wert bleibt, und der Bericht
  nennt das Feld. Fehlt ein Feld tief in einem Wert ganz, gilt es weiter als leer.

- **P4K-Import.** Kann der Import einen Namen, eine Beschreibung oder ein Kürzel nicht lesen, nennt der
  Bericht auch das, bei Schiffen, Items und ihren Anschlüssen, Materialien, Herstellern und
  Himmelskörpern gleichermaßen.
  Bisher blieb der gespeicherte Text ohne Hinweis stehen.

- **P4K-Import.** Ist der Name eines neuen Datensatzes länger als erlaubt oder der eines neuen
  Schiffs, Items oder Herstellers unlesbar, legt der Import ihn nicht an und meldet ihn. Ein anderer
  zu langer Text fehlt dann nur in der neuen Zeile.

- **P4K-Import.** Hat ein Frachtgitter, seine Halterung am Schiff oder die Größe eines Containers
  einen unbrauchbaren Wert, bleiben die gespeicherten Frachtgitter und Containergrößen stehen, und der
  Bericht nennt das Feld. Bisher gingen Werte des Gitters ohne Hinweis verloren.

- **P4K-Import.** Ein Item, dessen Angabe zur Spielbarkeit der Import nicht lesen kann oder nicht kennt,
  wird nicht mehr ausgeblendet, sondern gemeldet. Ist die Itemliste des Shops unlesbar, der es
  verkauft, oder das Produkt des Blueprints, der es herstellt, bleibt es ebenfalls sichtbar.

- **P4K-Import.** Solange eine Zutat eines Blueprints oder der Rohstofftyp eines Materials unlesbar ist,
  löscht und blendet der Import keine Materialien mehr aus, die davon abhängen, und meldet die Stelle.

- **P4K-Import.** Ein Wort, das der Import noch nicht kennt, etwa eine neue Art von Loadout, Frachtraum
  oder Waffenmodus, entfernt keine gespeicherten Daten mehr, sondern steht im Bericht.

- **P4K-Import.** Eine Korrektur mit einer unbekannten Zutaten-Art öffnet einen Prüffall, statt die
  Zutat stillschweigend wegzulassen.

- **P4K-Import.** Viele Korrekturen an Items mit unlesbaren Listen bremsen den Import nicht mehr aus.

- **Sternenkarte (Admin):** Aktionen und Einstellungen der Listen sind auf jeder Bildschirmgröße
  erreichbar. Auf dem Handy steht vor Typ, System, Sichtbarkeit, Einstellung und verknüpftem Objekt,
  was der Wert bedeutet.

- **Sternenkarte (Admin):** Ist der Name eines neuen Lagerorts schon vergeben, steht das am Namensfeld,
  und deine Eingaben bleiben erhalten. Der Dialog zeigt Klassenname und System des Objekts.

- **Sternenkarte (Admin):** Die Suche nach Objekten und nach UEX-Orten ignoriert Leerzeichen: „Area 18“
  findet „Area18“.

- **Sternenkarte (Admin):** Fehlt einem Objekt im Verknüpfungsdialog der Typ oder das System, steht dort
  kein loses Trennzeichen mehr.

- **Verknüpfungsdialoge (Admin):** Bei Sternenkarte, Shops und Fraktionen stehen Name und technischer Name
  jetzt in getrennten Zeilen.

- Admin P4K-Import: Ein fehlgeschlagener Lauf nennt seinen Grund auf Deutsch und Englisch und den nächsten Schritt. Hat ein Neustart des Servers einen Lauf erst nach dem Speichern unterbrochen, heißt er „Angewendet, Nacharbeit offen“ statt „Fehlgeschlagen“.

- Admin P4K-Import: Eine Vorschau lässt sich nicht mehr zweimal gleichzeitig anwenden. Antwortet der Server zu spät, schließt sich der Dialog mit einem Hinweis, und die Liste zeigt den Lauf, sobald er angelegt ist. Läufe, Prüfliste und Hinweis aktualisieren sich danach auch, wenn er sehr schnell fertig war oder die Liste zwischendurch nicht zu laden war.

- Admin P4K-Import und P4K-Korrekturen auf dem Smartphone: Grund und Zustand in der Prüfliste sind getrennt, leere Build-Zeilen entfallen, und die Filterfelder der Korrekturen haben volle Breite und Abstand zum Rand.

- Offene Lagerseiten aktualisieren sich jetzt auch nach dem Einbuchen, der Übergabe eines Auftrags,
  einer gelieferten Beschaffung und einer angenommenen Spende von selbst.

- Offene Lagerseiten und Sternenkarten zeigen auch von selbst, wenn das geteilte Lager eines Mitglieds
  mit der ersten Einheit in diese wechselt oder mit der letzten herausfällt.

- Auswahlfelder mit Suche (Nutzer, Material, Artikel, Orte) sagen jetzt, wenn die Suche fehlschlägt,
  statt „Keine passenden Nutzer" zu melden.

- **P4K-Import.** Kann p4kx nicht lesen, ob ein Ort im Spiel ein Lager hat, meldet der Import das Lager
  nicht mehr als entfallen und schließt auch keinen offenen Prüffall dazu.

- **P4K-Import.** Kann p4kx den Namen eines Kartenobjekts nicht lesen, steht das im Bericht.

- **P4K-Import.** Lehnt das Basetool eine Aktion an einem Prüffall ab, nennt die Meldung alle möglichen
  Gründe. Lässt sich die Prüfliste nicht laden, steht das dort statt „Import fehlgeschlagen“.

- **P4K-Import.** Ein Katalog, dessen Prüfung länger als fünf Sekunden dauert, meldet beim Hochladen
  keinen Fehler mehr. Bleibt die Antwort auf einen Upload oder das Anwenden aus, sagt die Seite, dass
  der Import trotzdem angelegt sein kann, und sucht ihn bis zu zwei Minuten lang in der Liste; so
  lange lässt sie keinen zweiten Upload zu.

- **Exchange-API-Referenz.** Die Referenz auf der Entwicklerseite blieb in jedem Browser leer; sie
  zeigt die Schnittstelle wieder an.

- **Logging.** Beim Einbuchen ins Lager, beim Speichern der Risikoklassen und beim Sortieren der
  Frequenztypen schreibt das Basetool keine Warnung `HV000271` mehr ins Log. Die Prüfung der
  Eingaben bleibt unverändert.

- **Stammdaten:** Ändert ein Admin Stammdaten, während die alte Fassung gerade geladen wird, bleibt diese nicht mehr stundenlang stehen.

- **Konten zusammenführen:** Nahmen beide Konten am selben Einsatz teil, gingen die Einnahmen und Ausgaben des aufgelösten Kontos dort verloren, und ein Platz in der Besatzung brach das Zusammenführen ab. Beides geht jetzt auf das Konto über, das bleibt, ebenso Einsatzleitung, geplanter Job und Kommentar, wenn sie dort fehlen.

- **Konten zusammenführen:** Waren beide Konten im selben Einsatz eingecheckt, werden die Zeiten verbunden. Liegt eine Lücke dazwischen, bleibt die längere Zeit.

- **Konten zusammenführen:** Wer in einer Operation schon ausgezahlt war, gilt danach weiter als ausgezahlt. Haben beide Konten Anteil an einer Operation mit Auszahlungen, wird das Zusammenführen mit einem Hinweis abgelehnt, bis die Auszahlungen dort zurückgenommen sind.

- **Datenbank.** Ein Schreibvorgang, dessen Eintrag gerade ein anderer Vorgang sperrt, wartet
  höchstens 25 Sekunden und wird dann abgebrochen, statt beliebig lange eine Datenbankverbindung zu
  belegen (`APP_DB_LOCK_TIMEOUT_MS`). Der Wert muss unter `APP_DB_QUERY_TIMEOUT_MS` liegen, sonst
  startet das Backend nicht.

- **Konten zusammenführen:** Haben beide Konten in einer noch offenen Operation verschiedene Auszahlungsarten, gilt danach für die ganze Operation die des Kontos, das bleibt. Vorher machte eine Spende des aufgelösten Kontos die gesamte Auszahlung zur Spende.

- **Konten zusammenführen:** Beim Vergleich der Zeiten zählt wie bei der Auszahlung nur noch, was zwischen Beginn und Ende des Einsatzes liegt. Vorher konnte ein fehlender oder später Check-out die richtige Zeit verdrängen.

- **Konten zusammenführen:** Alle Gründe, aus denen das Zusammenführen abgelehnt wird, erscheinen jetzt auf Deutsch und Englisch.

- **Registrierungen:** Ist über eine Registrierung schon entschieden, erscheint der Hinweis darauf jetzt auf Deutsch und Englisch.

- **Geldzusagen in Aufträgen.** Enter im Feld für den Betrag speichert jetzt die Zusage. Bisher beendete es sie.

- **Rückfragen.** Jede Rückfrage öffnet jetzt mit „Abbrechen“, „Zurück“ oder „Später“ als ausgewähltem Knopf, auch beim Stornieren einer Buchung. Ebenso öffnen Fenster, die eine fertige Menge vorschlagen, etwa beim Ausbuchen, beim Einlagern einer Ausbeute oder beim Annehmen einer Spende. Zweimal schnell Enter löscht und bucht also nichts mehr. Fehlt noch eine Pflichtangabe, ist stattdessen das erste Feld ausgewählt. Bei mehreren offenen Fenstern reagiert nur das oberste auf die Tastatur.

- **P4K-Import:** Ein Bauplan, dessen Item mit einem gleichnamigen zusammengefasst ist, wird jetzt diesem Item zugeordnet, statt zu fehlen; tragen mehrere Items den Namen, bekommt ihn ein sichtbares vor einem ausgeblendeten, und eine bestehende Zuordnung bleibt. Der erste Import nach dem Update meldet deshalb einmalig neue Baupläne. Doppelte Baupläne entfallen; weicht ein Bauplan in Zutaten oder Bauzeit ab, nennt der Bericht den Konflikt mit den anderen Bauplänen des Items. Auch ein schon gespeicherter doppelter Bauplan steht jetzt im Bericht.

- **P4K-Import:** Tragen zwei Baupläne oder zwei Aufträge im Export dieselbe Nummer, bleiben die gespeicherten Werte stehen und der Bericht zählt die Einträge, statt Werte zu vertauschen.

- **P4K-Import:** Ist der Anzeigename eines Steckplatzes kein gültiger Textschlüssel, bleibt die gespeicherte Ausstattung stehen und der Bericht nennt den Wert, statt den Schlüssel still zu löschen.

- **P4K-Import:** Die Vorschau zählt Kopien eines Items, das derselbe Import erst anlegt, nicht mehr als neue Items. Auch bei den Konzeptschiffen zeigt sie jetzt dieselben Zeilen wie das Anwenden, wenn der Import ein Schiff oder einen Hersteller neu anlegt oder ein Schiff seine Spieldaten-ID bekommt.

- **P4K-Import:** Die Anzahlen in der Liste der Importe, im Dialog zum Anwenden und im Bericht haben jetzt Tausendertrennzeichen.

- **P4K-Import:** Die Vorschau erkennt auch Verweise auf Items und Schiffe, die derselbe Import erst anlegt, etwa die Belohnung einer Ruf-Liste, und meldet dann dieselben Änderungen wie das Anwenden.

- **P4K-Import:** Die Vorschau rechnet bei Pledge-Schiffen, verschwundenen Einträgen und Konzeptschiff-Vorgaben mit den Werten, die der Import erst setzt, etwa einem neuen Herstellerkürzel oder einem zusammengeführten Schiff, und meldet damit dasselbe wie das Anwenden.

- **P4K-Import:** Die Vorschau zeigt auch die Prüffälle zu Rohstoffgruppen, die erst durch den Import entstehen, und zählt jeden doppelt aufgeführten Eintrag nur einmal. Vorschau und Anwenden übernehmen dabei beide den ersten, und der Bericht nennt die Anzahl der übrigen. Bisher galt bei Herstellern, Items, Schiffen, Rohstoffen, Rohstoffgruppen, Bauplänen und Bauplan-Kategorien der letzte.

- **P4K-Import:** Die Vorschau zeigt geänderte Bauplan-Rezepte, neue Shop-Standorte, Shops an einem umgezogenen Lagerort und umbenannte Fraktionen so, wie das Anwenden sie übernimmt.

- **P4K-Import:** Das Anwenden bricht nicht mehr ab, wenn ein Schiff, ein Hersteller oder ein Rohstoff den Namen übernimmt, den ein anderer Eintrag im selben Import abgibt.

- **Navigation:** Wird eine Änderung am Menü gespeichert, das Menü aber nicht neu geladen, sagt das Basetool das jetzt und behält das angezeigte Menü. Bisher blieb es stumm, der volle Reset meldete trotzdem Erfolg, und die nächste Änderung wurde fälschlich mit „In einem anderen Fenster geändert“ abgewiesen.

- **Favoriten:** Wer eine Seite als Favorit markierte und gleich danach die Favoriten umsortierte, verlor die neue Markierung ohne Hinweis; ein gerade entfernter Favorit kam zurück. Beide Änderungen bleiben jetzt erhalten.

- **Frachtkapazität:** Der P4K-Import übernimmt nur noch den normalen Frachtraum. Bei Schiffen mit
  Werkbank oder Fabricator war die Kapazität zu hoch, bei der Clipper etwa 14 statt 12 SCU.
  Container-Größen zählen nur noch für Frachtgitter. Ist nur die Gesamtsumme bekannt, gilt die
  Kapazität als unbekannt, und die Handelsroute nennt das als Grund, wenn sie das Schiff ablehnt.

- **Verbundene Anwendungen.** Bucht eine Anwendung Material in das Lager einer Einheit ein und geht die Antwort unterwegs verloren, wird die wiederholte Anfrage nicht noch einmal gebucht. Die Anwendung bekommt das Ergebnis der ersten Buchung.

- **Keine falsche Rückfrage mehr, wenn ein Eintrag gerade belegt ist.** Hält ein anderer Vorgang einen Eintrag zu lange fest, sagt das Basetool nur noch, dass er gerade an anderer Stelle bearbeitet wird und du es gleich noch einmal versuchen kannst. Es behauptet nicht mehr, jemand sei schneller gewesen, und deine Eingaben bleiben stehen.

- **Ein belegter Eintrag gilt nicht mehr als Ablehnung oder Ausfall.** War ein Auftrag gerade belegt, während das Basetool das Ergebnis einer ersetzten Bankbuchung nachprüfte, hieß es, der Geldvorgang sei abgelehnt; jetzt bleibt er offen und lässt sich erneut prüfen. Im Profil erscheint nicht mehr der Hinweis, das Basetool sei nicht erreichbar.

- **Hinweis auf fremde Änderungen auch bei Materialien, Lagernotizen und Einsatzzeiten.** Hat jemand den Eintrag inzwischen geändert, fragt das Basetool dort jetzt, ob es die aktuellen Werte laden soll. Bisher kam nur eine allgemeine Fehlermeldung.

- Änderst du ein Schiff, während ein neuer Patch eingetragen wird, bekommst du nach kurzer Zeit eine klare Meldung, statt dass die Seite hängt und das Schiff später doch oder doppelt im Hangar steht. Das gilt auch, wenn du ein Schiff einer Einsatz-Einheit zuweist, ein Loadout änderst oder ein geteiltes Loadout übernimmst.

- Gleicht eine verbundene Anwendung Schiffe ab oder ändern sich deine Leihschiffe, während du im Hangar mehrere Schiffe auf einmal änderst, bricht keiner der beiden Vorgänge mehr mit einem Fehler ab.

- **Eingaben auf allen Seiten.** Eine Aktualisierung der Seite wartet jetzt, bis das Wort fertig ist, das deine Tastatur gerade zusammensetzt, und bricht es nicht mehr ab.

- **Bedienung mit der Tastatur.** Nach einer Rückfrage oder einem Fenster springt der Fokus auf allen Seiten dorthin zurück, wo du warst, auch wenn sich die Seite inzwischen aktualisiert hat.

- **Ungespeicherte Eingaben.** Hast du „Verlassen“ gewählt und die Seite bleibt trotzdem offen, zum Beispiel nach einem Download, fragt sie beim nächsten Mal wieder nach.

- Lager: Lässt sich eine Notiz nicht speichern, nennt die Meldung jetzt den Grund, statt immer von einem zu langen Text zu sprechen.

- **Live-Aktualisierung:** Der Hinweis „Aktualisierungen verfügbar“ verschwindet jetzt, sobald die Seite den Abschnitt selbst neu geladen hat.

- Der Hinweis zu neuen Aktualisierungen verdeckt den Speichern-Knopf am Seitenende nicht mehr.

- Meldet eine verbundene Anwendung Schiffe oder Lagerbestand, während gerade ein Patchwechsel
  eingetragen wird, bekommt sie eine klare Absage (`PESSIMISTIC_LOCK`) und kann dieselbe Anfrage
  gleich wiederholen. Bisher kam ein Serverfehler, der offen ließ, ob etwas gespeichert wurde.

- **Baupläne.** Bei „Werte bei den gewählten Qualitäten" nennt jede Zeile eines Feuermodus mit mehreren
  Munitionsarten jetzt ihre eigene Munition statt immer der ersten.

- **Item-Aufträge.** Führt der Katalogabgleich gerade zwei doppelte Einträge desselben Items
  zusammen, lässt er einer Produktionsbuchung jetzt den Vortritt und versucht es kurz danach
  erneut. Bisher konnte die Buchung dabei mit einem Fehler abbrechen.

- **Lager, Materialbörse, Versorgung und Ankauf.** Wer genau dann ein Item neu einträgt, bekommt
  jetzt den zusammengeführten Eintrag statt einer Fehlermeldung. Ist das Item länger gesperrt, etwa
  durch einen laufenden P4K-Import, kommt nach kurzer Zeit die Bitte um einen neuen Versuch, und
  gespeichert ist nichts. Das gilt auch für Spenden, Item-Aufträge und Loadouts.

- **Anwendung verbinden:** Will sich eine Anwendung mit deinem Konto verbinden, siehst du auf der Zustimmungsseite immer ganz oben, welche es ist, und darunter die Warnung mit dem Code. Bei Anwendungen mit vielen Rechten war dieser Teil bisher am Handy und oft auch am PC abgeschnitten. Die Warnung ist jetzt auch besser lesbar.

- **Anmeldung:** Auch die Anmeldeseite wird in niedrigen Fenstern oben nicht mehr abgeschnitten. Damit „Anmelden“ und „Discord“ möglichst im Bild bleiben, sind die Abstände dort kleiner.

- **Benachrichtigungen.** „Operation abgeschlossen“ schreibt „Einsätze“ wieder richtig.

- **Gewinnrechner.** Zwei Kategorien mit gleichem Namen landen nicht mehr in einer gemeinsamen Gruppe.

- **Tabs am Handy.** Einsatz, Auftrag, Operation, Bankkonto, Mitglied und Leitung zeigen den geöffneten Tab
  jetzt auch dann, wenn er in der Leiste weiter rechts liegt.

- **Hangar.** Die Anzahl der Schiffe eines Typs bricht auf Handy und Tablet nicht mehr mitten in der Zahl um.

- **Formulare.** Der Löschknopf einer Zeile ragt beim Auftrag, beim Einbuchen ins Lager und beim Raffinerieauftrag nicht mehr über das Formular hinaus.

- **Loaner-Matrix.** Ist die Datenbank kurz nicht erreichbar, endet der wöchentliche Abruf der Loaner-Matrix nicht mehr
  bis zum nächsten Neustart des Servers.

- Ein Bereich einer Seite aktualisiert sich auch dann weiter, wenn du einen Link daraus weggezogen (Safari)
  oder die Maustaste außerhalb des Fensters losgelassen hast (Firefox). Bisher blieb er bis zum nächsten
  Klick stehen.

- **Änderungen beim Öffnen einer Seite.** Ändert jemand etwas, während deine Seite noch lädt, zeigt sie jetzt den neuen
  Stand. Bisher blieb der alte stehen, bis du neu geladen hast oder die nächste Änderung kam.

- **Katalog.** Wenn Materialien, Orte, Schiffstypen oder Hersteller nicht geladen werden können,
  bleiben die angezeigten Einträge und die Seitenadresse erhalten.

- **Auftragsgeld und Missionsvorlagen.** Nach einer Geldbereitstellung oder dem Löschen einer Missionsvorlage
  zeigt die Seite den neuen Stand auch dann sofort an, wenn gleichzeitig eine Live-Aktualisierung eintrifft.

- **Schiffsdaten.** Beim Ein- oder Ausblenden eines Schiffstyps oder Herstellers bleiben gleichzeitige
  Änderungen in der jeweils anderen Tabelle sichtbar. Die Herstellersuche bleibt erhalten.

- **Katalogsuche.** Live-Aktualisierungen lassen die gewählte Seite oder Suche in der Schiffsliste bestehen. Fehlgeschlagene Suchen im Katalog kannst du mit derselben Eingabe wiederholen.

- **Handelsrouten.** Bei der Neuplanung im Flug senken Verkaufserlöse den Kapitalbedarf des
  jeweiligen Schiffs. Ein abweichender Handelspreis lässt die letzte UEX-Preismeldung unverändert.

- **Handelsrouten.** Die Routenansicht und Exchange runden das benötigte Startkapital je Schiff
  auf volle aUEC auf. Dadurch reicht der angezeigte Betrag für die geplanten Käufe aus.

- **Handelsrouten.** Der Sicherheitsaufschlag muss zwischen 0 und 25 Prozent liegen. Das Basetool weist Bruchteile auch bei Anfragen verbundener Anwendungen zurück.

- **Handelsrouten.** Bei knappem Startkapital findet die Suche häufiger die gewinnstärkste
  Route für den Konvoi. Beim Optimieren bleibt auch die schnellste Route ohne unnötigen Zwischenstopp verfügbar.

- **Große Änderung bestätigen.** Die Seite zeigt für jede Art von Daten, welche Änderungen du später zurücknehmen kannst. Entfernt eine Anwendung Einträge, steht dort „entfernen“ statt „ändern“.

- **Bestätigungslinks.** Umfangreiche Änderungen verbundener Anwendungen laufen spätestens 30 Minuten nach ihrer Bereitstellung ab. Bereits vor dem Update geöffnete Bestätigungen verfallen beim Wechsel. Prüfe zuerst den aktuellen Stand und fordere nur noch fehlende Änderungen erneut an.

- **Gemeinsames Lager.** Unter „Verbundene Anwendungen“ erkennst du an verständlichen Namen, was eine App zuletzt im Lager geändert hat.

- **Verbundene Anwendungen.** Bei einer großen Rücknahme wartet die Seite auch über HTTP/1.1 bis zu 80 Sekunden auf das Ergebnis. So siehst du auch bei vielen Loadouts, welche Änderungen zurückgenommen wurden.

- **Loadout-Freigaben.** Der Dialog zum Beenden einer Freigabe nennt die richtige Aktion. Bei der Rücknahme von App-Änderungen siehst du den Zeitraum auf dem Handy sofort. Die Admin-Vorschau erhält den Fokus und zeigt Zeiten in der Seitensprache.

- **Datenschutz.** Abschnitt 13 erklärt die gemeinsame Zustimmung zu App-Rechten, das Beenden von Freigaben im Hangar und die Grenzen der Rücknahme unter „Verbundene Anwendungen“.

- **Verbundene Anwendungen am Handy:** Lange Rechte und lange Namen brechen um. Bisher wurde die Seite dadurch breiter als der Bildschirm, und „Zurücknehmen“ ließ sich nicht antippen.

- **Verbundene Anwendungen:** Nach dem Zurücknehmen springt die Tastatur- und Vorlese-Position zum Ergebnis statt an den Anfang der Seite.

- **Verbundene Anwendungen:** Trifft deine Bestätigung vieler Änderungen auf eine andere, gerade laufende Änderung, bleibt die Rückfrage erhalten, und du kannst sie noch einmal bestätigen. Bisher galt sie danach als abgelaufen.

- **Verbundene Anwendungen:** Wer die Änderungen einer Anwendung zweimal zugleich zurücknimmt, bekommt ein entferntes Schiff nur einmal zurück. Läuft die erste Rücknahme nach einer halben Sekunde noch, wird die zweite mit einem Hinweis abgelehnt und ändert nichts. Kommt keine Antwort, sagt die Seite, dass das Ergebnis offen ist, und bietet das Neuladen an.

- **Verbundene Anwendungen:** Wurde ein Gegenstand oder Material inzwischen mit einem anderen zusammengefasst, zeigen die Liste der Änderungen und das Ergebnis der Rücknahme jetzt den heutigen Namen statt „(ohne Namen)“.

- **Datenaustausch: Rückgängig nach mehreren Änderungen auf einmal.** Hat eine verbundene Anwendung denselben
  Eintrag in einem Schritt mehrmals geändert, stellt „Rückgängig" zuverlässig den Stand vor der ersten
  Änderung wieder her.

- **Loadouts.** Hangar und Einsätze aktualisieren sich auch, wenn eine verbundene Anwendung ein geteiltes Loadout übernimmt oder du ihre Änderungen rückgängig machst.

- **Hangar.** Wenn sich beim Filtern oder Blättern ein Loadout ändert, bleibt die gewählte Ansicht auch im Mitgliederhangar und in der Einheitenübersicht erhalten.

- **Hangar.** Beim Wiederherstellen eines Entwurfs bleibt der gewählte Schiffstyp auch bei mehreren angebotenen Typen erhalten.

- **Datenaustausch: Loadouts rückgängig machen.** Machst du die Änderungen einer verbundenen Anwendung
  rückgängig, kommen auch ersetzte und umbenannte Loadouts und die Aktiv-Markierung zurück, auch in mehreren
  Schritten nacheinander. Ein gelöschtes
  Schiff kehrt mit seinen Loadouts so zurück, wie sie vor der ersten Änderung der Anwendung waren. Teile
  und Lackierungen, die es im Katalog nicht mehr gibt, nennt die Seite je Loadout. Ein Schiff, das die
  Anwendung angelegt hat, bleibt stehen, wenn du daran eigene Loadouts oder Notizen hast.
  Fällt dabei ein Loaner weg, erfährst du, welche Loadouts mit ihm gelöscht wurden. Ist ein Loadout
  wieder da, aber nicht mehr aktiv, steht das ebenfalls da.

- **Datenaustausch: Massenänderungen.** Kürzt eine verbundene Anwendung einen Lagerposten in mehreren
  Schritten derselben Übertragung, zählt der Schutz vor Massenänderungen das wie eine einzige Kürzung.

- **Anmeldung:** Die Anmeldeseite spricht dich mit „du“ an wie der Rest des Basetools. Beim Verbinden einer Anwendung steht die Überschrift nur einmal da. Die Sprachauswahl lässt sich auf dem Handy leichter antippen.

- **Exchange-Sandbox.** Der Smoke-Test für Loadout-Notizen verwendet das vorbereitete Loadout
  „Sandbox Escort“. Gültige Beispiele scheitern nicht mehr am Platzhalter in der Adresse.

- **Blaupausen.** Auch nach einer Live-Aktualisierung des Katalogs siehst du bei Magazinen,
  wer sie herstellen kann. Nach einer Umbenennung bleibt die Zuordnung zum richtigen Produkt erhalten.

- **Katalog und Exchange.** Auch nach dem Verschieben eines Listeneintrags zeigt der Hinweis
  auf den korrigierten Wert. Haben zwei Quellen denselben Wert korrigiert, gilt die Korrektur
  des Katalogteams.

- **Preis-Übersicht.** Die angeheftete Navigation verdeckt die Auswahllisten für Materialien und Systeme nicht mehr.

- The Exchange loadout example puts the option index on the correct recipe step so clients can submit crafted qualities.

### Security

- **Anmeldedienst.** Keycloak 26.8.4 schließt rund 60 Sicherheitslücken, darunter mehrere
  Kontoübernahmen und Rechteausweitungen. Keine Änderung an Anmeldung oder Konfiguration.

- **Schiffe in Einsätzen.** Ein Einsatz gibt von einem Schiff nur noch Typ, Besitzer und die
  Loaner-Marke weiter. Name, Versicherung, Ort, Fitted-Status und Einheit gingen bisher unsichtbar an
  alle mit, die den Einsatz sehen dürfen; die Datenschutzerklärung nennt jetzt, was sichtbar ist.

- **Beträge.** Zahlen mit sehr großen Exponenten werden bei Bankbuchungen, Einsatzfinanzen,
  Lagerverkäufen und der Überweisungsgebühr sofort abgelehnt, statt den Server lange zu
  beschäftigen. Ein Verkaufsbetrag hat höchstens 15 Stellen vor und 4 nach dem Komma, die
  Überweisungsgebühr höchstens 4 Nachkommastellen.

- **Zahleneingaben.** Das Basetool lehnt Dezimalzahlen mit extrem großen oder kleinen Exponenten
  jetzt an zentraler Stelle ab, bevor es mit ihnen rechnet. Das gilt für Formulare, Anfragen,
  Preise in hochgeladenen Hangar-Dateien und die Preise von UEX und dem SC Wiki; normale Beträge
  sind nicht betroffen.

- **Überweisungsgebühr.** Der Server nimmt nur noch einen Satz von 0 bis unter 100 % mit höchstens
  vier Nachkommastellen an. Die Einstellungsseite nennt bei einem ungültigen Satz jetzt den
  erlaubten Bereich.

- **Kontolöschung:** Wird ein Konto gelöscht, während gerade eine Anfrage von ihm läuft, endet sein Zugriff mit der nächsten Anfrage und nicht erst nach bis zu fünf Minuten.

- **Rollen und Konten:** Ein Rollenentzug, eine Kontolöschung und eine Kontosperre gelten sofort, sobald sie im Basetool gespeichert sind, auch wenn der Anmeldedienst gerade langsam antwortet.

- **Protokolle.** Lehnt die Datenbank eine Anweisung ab, stehen deren Werte nicht mehr im Protokoll
  des Backends.

- Verify the full Ansible collection set offline and require a signed controller for provisioning.

- Block dependency review when a required graph or advisory result is missing.

- Separate automated dependency proposals from the authority to tag releases.

- Require verified build and release provenance before approving a promotion to testing or production.

- **Release images.** CI verifies both image architectures and signs all six release digests before applying release tags. Promotions fail if the registry returns a different digest.

- The runtime base pipeline proposes signed, scanned Alpine and UBI updates for review. New publications reject expired base pins.

- Immutable releases include signed dependency evidence and image manifests for offline verification.

- **CI monitoring.** Operations receives alerts for repository policy drift and missing or stale checks. The protected monitor uses a dedicated read-only GitHub App. Until 29 January 2027 at 18:00 UTC, one verified inventory gap can pass with a warning while coverage remains incomplete.

- **Supply chain monitoring.** Operations can see failed checks, missing evidence and verified image coverage separately.

## [v1.30.4](https://github.com/krt-profit/basetool/releases/tag/v1.30.4) - 2026-12-19

### Changed

- **Ruf.** „Mein Ruf“ zeigt jede Fraktion als eigene Kachel mit ihren Bereichen nebeneinander und
  dem Fortschritt „x / y erfasst“; eine erfasste Stufe zeigt ihren Platz auf der Leiter. Die
  Org-Einheit gruppiert die gehaltenen Stufen ebenso nach Fraktion und Bereich.

### Fixed

- **Schiffskatalog.** Zieht der P4K-Import einen Schiffstyp von einer Edition auf sein Basisschiff
  um, wandert die Spiel-UUID mit. Der UEX- und der SC-Wiki-Abgleich überspringen solche Schiffe
  nicht mehr als widersprüchliche Quelldaten; eine Migration repariert die bereits umgezogenen.

- **Schiffskatalog.** Konzeptschiffe, die UEX unter der Shop-Seite eines anderen Schiffs führt
  (Starlancer BLD, CSV-FM), werden nicht mehr mit diesem Schiff zusammengelegt. Eine Migration holt
  die beiden bereits zusammengelegten Schiffstypen zurück.

## [v1.30.3](https://github.com/krt-profit/basetool/releases/tag/v1.30.3) - 2026-12-19

### Changed

- **Datenbank.** `db-backend` hat eine viermal so große Sperrtabelle (`max_locks_per_transaction`
  256 statt 64), damit „Globales Lager leeren“ auch bei einem sehr großen Lager nicht mit „out of
  shared memory“ abbricht. Der neue Alarm
  `PostgresLockTableFilling` warnt, wenn die Tabelle dauerhaft über die Hälfte gefüllt ist; das
  PostgreSQL-Dashboard zeigt die Auslastung.

- **Patchwechsel: Warnung bei rückdatierter Live-Zeit.** Die Vorschau zählt Lager-Posten, die vor
  der Live-Zeit angelegt und danach noch geändert wurden, und warnt neben dem Feld, denn der Wipe
  entfernt sie trotzdem. Das Feld startet leer; leer gilt der Zeitpunkt des Auslösens.

- **Aussehen.** Das Basetool folgt dem Design 3.0 der Website: Überschriften sind grau statt
  orange und nicht mehr in Großbuchstaben, Hinweise haben einen farbigen Streifen links,
  Statusfarben und Eingabefelder entsprechen der Website, und Links im Fließtext sind grau und
  unterstrichen. Die Anmeldeseite sieht genauso aus.

### Fixed

- **Patchwechsel und Leihschiffe.** Löscht ein Patchwechsel im Spiel gekaufte Schiffe, enden deren
  Leihschiffe jetzt sofort mit ihnen. Bisher blieben sie bis zur nächtlichen Reparatur im Hangar
  und in Einsatz-Einheiten stehen und lösten danach den Alarm `LoanerDriftRepaired` aus.

- **Patchwechsel und Spendenzusagen.** Der Lager-Wipe zieht jetzt jede Zusage zurück, deren
  Reservierung auf einer gelöschten Zeile liegt, auch wenn eine Zusammenführung sie dorthin
  verschoben hat. Solche Zusagen blieben bisher offen und hätten beim Empfang Bestand ohne Gegenstück
  gebucht.

- **Patchwechsel auslösen.** Auslösen und Vorschau warten jetzt bis zu 80 Sekunden auf das Backend
  statt fünf. Ein großer Patchwechsel wird so nicht mehr als fehlgeschlagen gemeldet, obwohl er
  durchgelaufen ist, und die Vorschau zeigt auch bei viel Bestand ihre Zahlen.

- **Seiten ohne Glocke.** Fehlerseiten, Freigabe-Warteseite, Nutzungsbedingungen, Home-Location
  beim Patchwechsel und Seiten für abgemeldete Besucher laden das Benachrichtigungs-Skript nicht
  mehr und fragen nicht mehr vergeblich nach ungelesenen Benachrichtigungen. Echte Skriptfehler auf
  diesen gesperrten Seiten erreichen jetzt das Fehler-Monitoring.

- **Patchwechsel und gleichzeitige Auftragsänderungen.** Ein Patchwechsel hält jetzt alle
  Auftrags- und Lagerbuchungen an, bis er fertig ist; sie laufen danach weiter. Ein Lager-Wipe
  scheitert so nicht mehr an der Größe des Lagers, und Raffinerie-, Spenden-, Ankauf-, Lösch- und
  Zusammenführungsaktionen können mit ihm keine Verklemmung mehr auslösen.

- **Patchwechsel: Missionen mit zugewiesenem Lager.** Entfernt ein Lager-Wipe Posten, die einer
  Mission zugewiesen waren, aktualisiert sich die Missionsseite jetzt sofort, und das Audit-Ereignis
  des Lagers zählt die betroffenen Missionen.

- **Patchwechsel mit Währungs-Wipe.** Eine wartende Auszahlung aus der Bank-Kontoposition eines
  Auftrags wird jetzt immer storniert, auch wenn sie nach der Live-Zeit eingereicht wurde; Auftrag
  und Bank behalten so denselben Betrag. Ein späterer Wipe bricht nicht mehr an einer
  Gutschrift oder an alten Beträgen mit Nachkommastellen ab und zählt ein schon gestopptes Konto
  nicht doppelt.

- **Patchwechsel.** Hängt eine andere Transaktion, bricht das Auslösen nach 20 Sekunden Warten auf
  eine Sperre ab und meldet einen Konflikt, statt nach dem Zeitlimit der Seite unbemerkt doch noch
  zu buchen.

## [v1.30.2](https://github.com/krt-profit/basetool/releases/tag/v1.30.2) - 2026-12-18

### Fixed

- **P4K-Import.** Ein Schiffstyp, der noch die GUID einer Sonderedition trägt (etwa die Carrack
  „Best in Show 2950“), wechselt beim nächsten Import auf sein Basisschiff, auch wenn seine
  Beschreibung aus dem SC Wiki stammt. Die Beschreibung bleibt erhalten, und der Typ zeigt danach
  zum Beispiel die Standardausrüstung des Basisschiffs. Das gilt auch für eine Korrektur, die ein
  Admin im Prüffall bestätigt hat.

- **P4K-Import (Admin): Prüffall einer Schiffsbasis.** Hält kein Schiffstyp die GUID einer
  Schiffsbasis, zeigt ihr Prüffall jetzt die Schiffstypen, die eine ihrer Varianten halten, zur
  Prüfung an, statt leer und blockiert zu bleiben.

- **P4K-Import, scmdb.** Ein Hersteller in scmdbs Liste wird jetzt wie beim Import einer Marke
  zugeordnet, auch über den Namen der Hersteller-Zeile im Basetool (etwa „MaxOx", dessen Datensatz
  den Namen von Aegis trägt). Ein Label eines Blueprints korrigiert den englischen Namen des
  hergestellten Items. Damit bleiben die sechs MaxOx-Waffen und die zwei Antium-Blueprints nicht
  mehr als „nicht zugeordnet" stehen.

- **Blaupausen.** Deine Einträge der BlackFire-, BlueFlame- und WhiteHot-Rennhelme und -Rennanzüge
  unter ihren alten Namen gehören nach dem nächsten P4K-APPLY wieder zu ihrem Neutrino-Produkt.
  Benennt der SC-Wiki-Abgleich eine Blaupause um, bleibt der alte Name ebenfalls ein Name des
  Produkts (Migration V518).

- **Raffinerie-Auftrag.** Die SCU-Menge eines Materials zeigt nach dem Speichern weiter den
  richtigen Wert (z. B. 0,29 statt 290), auch nach einer Änderung von anderer Seite und nach dem
  Screenshot-Import.

- **Raffinerie-Auftrag.** Ist das gespeicherte Eingangsmaterial inzwischen ausgeblendet, zeigt das
  Formular es weiter an, markiert als „Ausgeblendet“, und behält es beim Speichern, bis ein anderes
  Material gewählt wird.

- **Aufträge.** Der Herstellungs-Dialog trägt einen vorbelegten Verbrauch mit Nachkommastellen wieder
  richtig ein: 0,29 SCU bleiben 0,29 und werden nicht als 29 angezeigt und gebucht.

- **Lager.** Ein wiederhergestellter Entwurf beim Einbuchen behält Mengen mit Nachkommastellen in
  zusätzlichen Einträgen und Zuordnungen: 7,5 SCU bleiben 7,5 statt 75.

## [v1.30.1](https://github.com/krt-profit/basetool/releases/tag/v1.30.1) - 2026-12-18

### Fixed

- **Datenbank.** `db-backend` bekommt 512 MB `shared_buffers` statt 384 MB, weil die Datenbank mit den
  neuen P4K-Daten auf 336 MB gewachsen war und `PostgresDatabaseOutgrowsSharedBuffers` auslöste.

- **P4K-Import.** Der Änderungsbericht behält die nicht zugeordneten Einträge einer Art nur noch beim
  letzten vollständigen Lauf, statt dieselbe Liste bei jedem APPLY erneut zu speichern; ältere Läufe
  zeigen weiter ihre Zahlen (Migration V517).

- **Katalog.** Die täglichen UEX- und Wiki-Abgleiche schreiben bei Items und Blueprints nur noch
  geänderte Spalten, statt die gespeicherten Wiki-Daten jedes Mal neu abzulegen.

## [v1.30.0](https://github.com/krt-profit/basetool/releases/tag/v1.30.0) - 2026-12-17

### Added

- **P4K-Import.** Der Import liest den reduzierten Basetool-Katalog von p4kx 0.5.1
  (`p4kx catalog basetool`). Dazu kommen die
  ATLS-Exosuits als eigene Fahrzeugart, die Artikel der Shops, die Schiffe der Lackierungen und die
  Untertypen der Fahrzeug-Ports.

- **Monitoring: Frühwarnung für die Datenbank.** `PostgresTableSeqScanHeavy` meldet eine Tabelle über
  2000 Zeilen, die eine Stunde lang mit mehr als 1000 Zeilen/s sequenziell gelesen wird (ein fehlender
  Index), `PostgresDatabaseOutgrowsSharedBuffers` eine Anwendungsdatenbank über 80 % von
  `shared_buffers`. Das PostgreSQL-Dashboard zeigt beides.

- **P4K-Import, Sternenkarte.** Der Import übernimmt aus dem reduzierten Katalog, welche Orte das
  Spiel als Spieler-Lager registriert (mit den Flags „für Spieler sichtbar", „gesetzlich" und
  „Beschlagnahme" sowie dem Ort, dessen Lager ein anderer mitnutzt). Die Objektliste unter
  „Sternenkarte" zeigt das in der neuen Spalte „P4K: Lager"; Lagerorte legt der Import weiterhin
  nicht an.

- **Lager und Materialbörse: Türme auf editierbaren Ports.** Ein Turm oder Utility-Turm ist jetzt
  auch buchbar, wenn ein angebotener Schiffstyp ihn in seiner Standardausstattung auf einem
  editierbaren Port trägt, etwa der VariPuck S1. Fest verbaute Türme wie die Kamera-Türme der Idris
  bleiben draußen. Der P4K-Import speichert dafür die Standard-Halterungen je Fahrzeug
  (`game_item_default_mount`, ab p4kx 0.5.1).

- **P4K-Import.** Zu jedem Wert von Items, ihren Blueprint-Basiswerten, Herstellern, Schiffstypen,
  den Ports ihrer Standard-Loadouts, Sternenkarten-Objekten, Shops und ihren Sortimenten,
  Lackierungen, Standard-Halterungen, Schiffsvarianten, Rohstoffen, Ressourcengruppen,
  Bauplan-Kategorien und Bauplänen mit ihren Rezepten speichert der Import, ob er nur aus
  unverschlüsselten Spieldateien stammt. Überschreibt eine andere Quelle den Wert, verliert er
  diese Herkunft, bis der nächste Import ihn wieder bestätigt.

- **Schiffskatalog.** Der P4K-Import liest den gepflegten Pledge-Datensatz von p4kx 0.5.1: Schiffe, die RSI verkauft, die aber noch nicht flugbereit sind, werden als Konzeptschiffe markiert und zeigen ihren Stand („Im Konzept" / „In Produktion"); fehlt ein solches Schiff im Katalog, legt der Import es auf Wunsch an. Unklare Fälle landen in der Prüfliste, und ein Lauf, der zu viele Markierungen auf einmal ändern würde, wartet auf die Bestätigung des Admins.

- **Schiffskatalog.** Schiffstypen tragen ihre RSI-Identität (RSI-Schiffs-ID, Shop-Slug und Shopname). Darüber finden der UEX-Abgleich, die Vorschläge der Loaner-Matrix und der Exchange (`rsiName`) ein Schiff auch dann, wenn sein Name abweicht.

- **Blueprints.** Das Rezept einer Waffe zeigt Schaden und Feuerrate je Feuermodus und Munition bei
  der gewählten Qualität, bei Schrotflinten je Projektil und je Schuss. Die Werte stammen aus dem
  P4K-Katalog; eine Waffe ohne solche Werte zeigt weiter den einen Grundwert.

- **Sternenkarte (Admin): Lagerort-Vorschläge.** `/admin/starmap` listet die sichtbaren Objekte, auf
  denen das Spiel ein Spielerlager registriert und die noch keinen Lagerort haben. Ein Admin legt den
  Lagerort über den bestehenden Dialog an oder verwirft den Vorschlag endgültig (auditiert); der
  Import selbst legt weiter keine Lagerorte an.

- **P4K-Import (Admin): Prüffall für Lagerorte ohne Spielerlager.** Bietet das Spiel an einem
  Lagerort – direkt am Sternenkarten-Objekt oder über Stadt bzw. Station – kein nutzbares
  Spielerlager mehr an, öffnet der Import einen Prüffall. Der Admin behält den Lagerort oder blendet
  ihn in den Auswahllisten aus (auditiert); der Import selbst löscht oder versteckt keine Lagerorte.

- **P4K-Import: Ruf der Fraktionen.** Der Import übernimmt die Rufstufen, Rufbereiche, Rufkontexte
  und den Fraktionsruf des Spiels mit Verbündeten, Feinden, den Schwellen für Feindschaft und
  Bündnis und den Rufbereichen, die freigegebene Aufträge einer Fraktion vergeben; Bericht und
  Ergebnis der Importseite zählen die vier neuen Arten (REQ-P4K-089).

- **Rolle „Catalogue Curator“.** Admins können die neue Rolle auf der Mitgliederseite vergeben. Sie
  öffnet die Katalogpflege ohne den übrigen Adminbereich: P4K-Prüffälle und Laufberichte,
  Sternenkarte, Shops, Items, Materialien, Orte und die Sichtbarkeit in den Schiffsdaten. Der
  P4K-Import selbst und das Löschen eines Materials bleiben Admins vorbehalten.

- **P4K-Import: Fraktionen und Rufbelohnungen.** Der Import übernimmt die Fraktionen des Spiels
  (Art, Haltung gegenüber Fremden, Festnahme- und Polizeirechte, Verbündete, Feinde, Eigenbeschuss
  und zugehöriger Fraktionsruf) und die Belohnungslisten der Rufstufen; Bericht und Ergebnis der
  Importseite zählen die zwei neuen Arten (REQ-P4K-090).

- **P4K-Import.** Ein falscher Wert der Spieldaten lässt sich als Korrektur hinterlegen, die jeder
  Import anwendet, bis sie aufgehoben wird; der Änderungsbericht zeigt sie als „Korrigiert“.
  Behebt CIG den Wert, ändert sich der Rohwert oder trifft die Korrektur nichts mehr, öffnet der
  Lauf einen Prüffall, den die Katalogpflege behält oder mit „Korrektur aufheben“ schließt.

- **Ruf der Mitglieder: Backend.** Mitglieder speichern je Fraktion und Rufbereich eine Rufstufe aus
  den Ranglisten des P4K-Katalogs, Admins pflegen die eines Mitglieds; jede Änderung landet im neuen
  Audit-Bereich „Ruf“, im Datenexport und im Kontozusammenführen (REQ-REP-001…005).

- **Seite „Mein Ruf“.** Unter „Persönlich“ halten Mitglieder ihre Rufstufe je Fraktion und Bereich
  fest; eine Auswahl speichert sofort, Suche und Filter „Erfasst · Offen“ grenzen die Liste ein, und
  offene Seiten folgen live. Admins pflegen den Ruf eines Mitglieds im neuen Mitglieder-Tab „Ruf“
  (REQ-REP-006).

- **P4K-Import.** Vor jedem APPLY liest das Backend die scmdb-Liste bekannter Fehler der
  Spieldaten für den importierten Build und übernimmt ihre Einträge als Korrekturen mit Quelle
  scmdb; eine eigene Korrektur der Katalogpflege hat Vorrang. Die Importseite zeigt die geltende
  Liste, liest sie auf Knopfdruck neu und erlaubt, einzelne scmdb-Korrekturen mit Begründung zu
  deaktivieren und wieder zu aktivieren.

- **Ruf der Org-Einheit.** Die Seite „Ruf“ hat neben „Mein Ruf“ den Tab „Org-Einheit“: je Fraktion,
  Bereich und Rufstufe, wie viele Mitglieder der Einheit sie halten und wer, filterbar nach Fraktion,
  Bereich und Mindeststufe. Der Tab folgt jeder Änderung live (REQ-REP-007).

- **Ruf freigeben.** Im Profil kann jedes Mitglied seinen Ruf dem ganzen Kartell zeigen
  (standardmäßig aus). Dann erscheint es im Tab „Org-Einheit“ jeder Einheit, außerhalb der eigenen
  Einheiten mit dem Hinweis „kein Einheitsmitglied“; wer die Seite öffnen darf, ändert sich nicht
  (REQ-REP-008).

- **Ruf beim Patchwechsel zurücksetzen.** Der Patchwechsel hat die Option „Fraktionsruf zurücksetzen“ (beim Full Wipe vorbelegt): Sie löscht alle Rufstufen, die vor der Live-Zeit gespeichert wurden, wie das Spiel den Ruf zurücksetzt. „Mein Ruf“ und der Tab „Org-Einheit“ aktualisieren sich sofort (REQ-PATCH-019).

- **Blueprints.** Strahlwaffen wie Bergbaulaser und Energie-SMGs zeigen im Rezept ihren Schaden je
  Sekunde bei der gewählten Qualität („Schaden je Sekunde"), statt „kein Wert im Katalog". Der
  P4K-Import übernimmt den Wert aus dem reduzierten Katalog von p4kx.

- **Lager.** Beim Einbuchen nimmt eine Buchung bis zu 50 Einträge auf: „Weiteren Eintrag
  hinzufügen“ ergänzt Material, Qualität, Menge und Lagerort, alle übrigen Angaben gelten für jeden
  Eintrag. Die Buchung gelingt ganz oder gar nicht; ein abgelehnter Eintrag wird benannt, und
  Aufträge und Einsätze werden bei mehreren Einträgen danach im Lager zugeordnet.

- **Blueprints.** Strahlwaffen wie Bergbaulaser zeigen im Rezept neben dem Schaden je Sekunde ihre
  Reichweite („Voller Schaden bis 60 m", „Kein Schaden ab 180 m"). Der P4K-Import übernimmt die
  Werte aus dem reduzierten Katalog ab p4kx 0.5.3.

- **Treibstoff aus den Spieldateien.** Der Hangar zeigt je Schiff, wie viel Wasserstoff und
  Quantum-Treibstoff seine Standard-Tanks fassen (in SCU, ohne externe Tanks); die Artikelseite im
  Lager zeigt das Tankvolumen eines Tanks. Die Werte kommen aus dem P4K-Import (p4kx 0.5.3);
  die wenigen, uneinheitlichen UEX-Werte entfallen.

- **Ports ab Werk auf der Artikelseite.** Das Lager zeigt bei einem Teil seine Ports aus den
  Spieldateien: Größen, Typen, fest verbaute Plätze und was ab Werk eingebaut ist (etwa die Aufsätze
  einer Waffe oder die Geschütze eines Turms). Sie ersetzen dort die Port-Angaben aus dem SC Wiki;
  bis p4kx die Port-Texte liefert, erscheinen viele Ports unter ihrem technischen Namen.

- **Hangar: Containergrößen.** Ein Schiffstyp zeigt neben dem Treibstoff, welche Frachtcontainer
  seine Cargo-Grids aufnehmen, z. B. „Container: 1–32 SCU“. Die Größen leitet der P4K-Import aus
  den Grids und den Containermaßen der Spieldateien ab (ab p4kx 0.5.3).

- **Blaupausen-Rezept: Werkzeugstrahlen.** Die Feuermodus-Liste nennt Bergungs-/Reparatur-, Heil-,
  Sammel- und Traktorstrahlen als eigene Modus-Arten statt „Sonstiger“ und zeigt ihre Werte aus den
  Spieldateien: Reparaturraten, Materialeffizienz, Dosis und Sammelrate.

- **Blaupausen-Rezept: Bergbaulaser.** Das Rezept eines Bergbaulasers zeigt unter seinen
  Feuermodi eine Zeile „Laser“ mit den Werten aus den Spieldateien: Mindestleistung, Instabilität,
  Ladefenster und -rate, Widerstand, Splitterschaden, Clusterfaktor und inertes Material. Der
  P4K-Import liest sie ab p4kx 0.5.3.

### Changed

- **P4K-Import.** Einen reduzierten Katalog, den p4kx ohne Archivschlüssel oder mit ungelesenen
  verschlüsselten Einträgen exportiert hat, lehnt der Upload ab (Grund `incomplete_export`, mit
  Alert); einen reduzierten Katalog älter als p4kx 0.5.1 ebenso (Grund `schema_version`). Den
  Waffenschaden einer Waffe, deren Munition über ein anderes Magazin kommt (etwa beim Multitool),
  liefert der Katalog nicht; dieser Wert bleibt wie gespeichert.

- **P4K-Import.** Das Limit für den im Speicher gehaltenen Teil eines Katalogs liegt bei
  256.000.000 Byte (`krt.p4k-import.held-limit-bytes`).

- **P4K-Import.** Ein APPLY schreibt den Standard-Loadout eines Schiffstyps nur noch neu, wenn er
  sich geändert hat; unveränderte Port-Bäume bleiben stehen, der Import läuft dadurch deutlich
  schneller.

- **Aufträge.** Die Auftragsauswahl im Lager und die Bedarfsübersichten der Aufträge laden schneller:
  Gegenstände, Blaupausen und Materialien werden nicht mehr für jede Bedarfszeile neu gelesen, sondern
  nur einmal pro Eintrag.

- **P4K-Import.** Der Upload nimmt nur noch reduzierte Kataloge von p4kx 0.5.2 oder neuer an;
  ältere lehnt er ab (Grund `schema_version`).

- **P4K-Import.** Multitools und Salvage-Reparaturwerkzeuge bekommen ihren Waffenschaden jetzt aus
  der Munition ihres angesetzten Magazins. Feuermodi „Salve" zeigen Schaden und Feuerrate innerhalb
  der Salve, Feuermodi „Aufgeladen" den Schaden bei voller Ladung, ohne Feuerrate.

- **Abhängigkeiten.** Flyway 13.14, springdoc 3.3, Jackson 2.23.1/3.3.1, Gradle 9.9.4 und
  Node.js 26.15 sowie aktuelle Images für Prometheus 3.17, redis_exporter 1.100, lego 5.10.2,
  PostgreSQL 18 und Redis 8. Keine Änderung an Oberfläche oder Konfiguration.

- **Betrieb.** Der UEX-Item-Sync warnt nicht mehr täglich über UUIDs, die UEX bekanntermaßen falsch
  liefert (kopierte UUIDs von Item-Varianten, vom P4K bestätigte Zeilen). Nur eine unerklärte
  Abweichung erscheint als „Widersprüchliche Quelldaten“ im UEX-Sync-Bericht und als eine WARN pro
  Lauf.

### Removed

- **P4K-Import.** Der Import liest nur noch den reduzierten Basetool-Katalog von p4kx 0.5.1 oder
  neuer. Einen Katalog im bisherigen Format (Version 2, p4kx 0.4) lehnt der Upload mit dem Grund
  `schema_version` ab.

### Fixed

- **Kartellbank.** Eine stornierte Buchung trägt im Buchungsverlauf beider Kontoansichten den Chip
  „Storniert" und bietet kein „Stornieren" mehr an, das nur mit einem Konflikt geendet hätte.

- **Kartellbank.** Die Halter-Buchungen tragen bei einer stornierten Buchung ebenfalls den Chip
  „Storniert", und Kontoauszug und Drei-Monats-Bericht weisen sie als „(storniert)" aus, wenn das
  Storno im gewählten Zeitraum liegt.

- **Kartellbank.** Auf einem Tablet passt der Buchungsverlauf eines Kontos in seine Box: „Stornieren"
  ist ohne seitliches Scrollen erreichbar, und die Gegenpartei bekommt mehr Platz.

- **P4K-Import.** Ein Item oder Schiff mit einer Schwester-Herstellerangabe (etwa „GRIN_Weapons“
  für Greycat Industrial) bekommt seinen Hersteller schon beim ersten Import, und ein vorhandener
  Hersteller wird nicht mehr an die Schwesterangabe statt an seine Marke gebunden. Ein zweiter
  Import desselben Katalogs meldet keine Änderung mehr.

- **P4K-Import.** Die Vorschau meldet dieselben Zeilen wie der Import danach: Eine
  Schwester-Herstellerangabe, eine Schiffsedition oder eine Item-Kopie, deren Basis im selben Lauf
  einen Eintrag ohne P4K-GUID übernimmt, erscheint auch in der Vorschau als abgedeckt statt als
  GUID-Konflikt.

- **P4K-Import.** Legt ein Import einen neuen Hersteller an, zeigt auch die Vorschau, dass vorhandene
  Items und Schiffe dieses Herstellers ihn bekommen; bisher fehlte diese Herstelleränderung nur in
  der Vorschau.

- **P4K-Import.** Die Vorschau meldet dieselben Zeilen wie der Import danach, wenn ein Eintrag im
  selben Lauf einen neuen Namen oder Klassennamen bekommt: Spätere Datensätze finden ihn unter dem
  neuen Namen, und der alte Name ist frei – statt eines falschen „Hinzugefügt“ oder GUID-Konflikts.

- **P4K-Import.** Die Frachtkapazität eines Schiffs übernimmt der Import nur noch, wenn p4kx sie als
  vollständig ausweist (`cargo.scuComplete`), nicht schon, wenn kein Frachtgitter unlesbar ist. Bei
  Fahrzeugen wie Cyclone, Nox, Centurion und Spartan bleibt damit der gespeicherte Wert; eine
  Abweichung erscheint im Sync-Bericht.

- **P4K-Import.** Ein reduzierter Katalog mit einer einzelnen übergroßen Loadout-Zeile wird beim
  Upload als `too_large` abgelehnt, statt beim APPLY den Heap des Backends zu erschöpfen. Das
  Limit pro Zeile liegt bei 16.000.000 Byte (`krt.p4k-import.loadout-row-limit-bytes`); die größte
  Zeile des reduzierten LIVE-Exports misst 1,7 MB.

- **Tabellen auf dem Smartphone.** Steht in einer gestapelten Tabellenzeile eine leere Zelle, endet
  die Zeile nicht mehr mit einem überzähligen Trennpunkt.

- Admin-Audit-Log: Der Ereignistyp-Filter im Bank-Tab zeigt keinen unaufgelösten Schlüssel mehr: Das Ereignis „Gelöschte Konten erneut gelöscht oder aus der Sperrliste entfernt" gehört zum Rollen-Tab und ist nur noch dort filterbar.

- **„Org-Einheit“ folgt Mitgliederwechseln live.** Tritt ein Mitglied einer Org-Einheit bei oder
  verlässt es sie, aktualisiert sich der Tab „Org-Einheit“ der Ruf-Seite ohne Neuladen
  (REQ-ORG-033, REQ-REP-007).

- **Discord-Anmeldung.** Eine abgelehnte Discord-Anmeldung zeigt wieder den Grund (kein Mitglied des
  Discord-Servers bzw. ohne Rolle „KRT-Mitglied“, oder schon ein Konto vorhanden) statt „Die Aktion
  ist nicht mehr gültig.“; die Seite lässt sich jederzeit neu laden. Neue Blackbox-Probe und Alarm
  `KeycloakLoginNoticeBroken` überwachen sie.

- **Einsätze.** Ein Feld, das per Tastatur oder Scrollen ins Bild kommt, liegt nicht mehr unter dem
  angehefteten Kopf oder der Speicherleiste. Auch „Wiederherstellen" eines Entwurfs ist nach dem
  Neuladen wieder sicher klickbar.

- **Alle Seiten.** Ein Feld oder Abschnitt, der per Tastatur, Sprunglink oder Scrollen ins Bild
  kommt, liegt nicht mehr unter der Kopfleiste, der Fußleiste oder der Tab-Leiste am Handy.

- **Formulare mit Speichern-Leiste.** Ein Feld, das per Tastatur oder Scrollen ins Bild kommt, liegt
  nicht mehr unter der angehefteten Speichern-Leiste.

- **Lager: Zuordnen-Popup und Auswahllisten.** Ein Popup oder eine Auswahlliste, die dicht am
  Footer aufgeht, öffnet sich jetzt darüber, statt unter dem Footer zu liegen.

- **Einsatz: Crew-Board ziehen.** Hält man einen Teilnehmer direkt unter dem angehefteten Einsatzkopf
  oder den Tabs, scrollt die Seite nach oben, nicht erst über der Kopfzeile. Wer ihn über Kopfzeile,
  Einsatzkopf oder Tabs loslässt, bricht den Zug ab, statt ihn aus seiner Einheit zu nehmen.

- **P4K-Import.** Das Salvage-Repair-Multitool bekommt seinen Schaden aus den Spieldateien statt
  den gespeicherten Wert zu behalten: Eine Waffe, die das angesteckte Magazin verschießt, nimmt die
  Munition des Aufsatzes, den p4kx 0.5.3 ihrem Primärmagazin zuordnet.

- **Monitoring / Edge-Dashboard.** Die Panels zum Post-Quantum-Anteil und zu den
  Key-Exchange-Gruppen zeigen wieder Daten, und der Alarm `EdgePostQuantumKeyExchangeAbsent` kann
  wieder auslösen: Alloy schneidet den Zeilenumbruch ab, den das Journal an jede Container-Zeile
  hängt. Das Panel „Edge error-line rate" zählt nur noch Zeilen aus dem Fehler-Log der Edge statt
  aller Edge-Zeilen.

### Security

- **Edge.** Der Webserver läuft auf nginx 1.31.11. Die Version schließt sechs Sicherheitslücken,
  darunter einen Absturz bei TLS-1.3-Keepalive-Verbindungen und einen Use-after-free bei HTTP/3.
  Keine Änderung an Oberfläche oder Konfiguration.

## [v1.29.1](https://github.com/krt-profit/basetool/releases/tag/v1.29.1) - 2026-12-10

### Changed

- **Aufträge – Geld bewegen.** Hält die gewählte Herkunft zu wenig Auftragsgeld, erklärt der Dialog,
  warum Speichern gesperrt ist, und nennt bei einer Auszahlung vom Bankkonto die persönlichen
  Geldhalter des Auftrags.

### Security

- Keycloak-Image: Die von Keycloak 26.8 mitgelieferte Guava 33.6.0 (CVE-2026-102554, Denial of Service bei der Deserialisierung) wird im eigenen Image durch Guava 33.8.0 ersetzt, bis Keycloak selbst nachzieht.

## [v1.29.0](https://github.com/krt-profit/basetool/releases/tag/v1.29.0) - 2026-12-10

### Added

- **Monitoring: quantensicherer Schlüsselaustausch an der Edge sichtbar.** Das Zugriffsprotokoll der
  Edge nennt die ausgehandelte Schlüsselaustauschgruppe. Das Edge-Dashboard zeigt den Anteil der
  Anfragen mit hybridem Post-Quanten-Schlüsselaustausch je Host, und ein Alarm meldet, wenn die Edge
  ihn nicht mehr anbietet.

### Changed

- **Exchange-Sandbox.** Das Keycloak-Image der Sandbox läuft jetzt auf Java 25 und handelt TLS
  bevorzugt mit dem hybriden Post-Quanten-Schlüsseltausch `X25519MLKEM768` aus.

### Fixed

- **Monitoring: Tracing startet wieder.** Backend, Frontend und Ingest starten mit
  `MONITORING_TRACING_ENABLED=true` wieder, statt am TLS-Bundle des OTLP-Exporters abzubrechen; die
  Spans gehen weiter per mutual TLS 1.3 an Alloy.

### Security

- **Quantensicherer Schlüsselaustausch.** Die Verbindungen zur Datenbank handeln jetzt den hybriden
  Post-Quanten-Schlüsselaustausch X25519MLKEM768 aus, wie es die Anwendungen, Redis und der
  öffentliche Zugang bereits tun. Heute mitgeschnittener Verkehr bleibt so auch gegen künftige
  Quantenrechner geschützt.

- **Keycloak.** Der Anmeldeserver läuft auf einem eigenen Image (`basetool-keycloak`) mit Java 25
  und handelt TLS bevorzugt mit dem hybriden Post-Quanten-Schlüsseltausch `X25519MLKEM768` aus. Das
  Image wird mit jedem Release signiert, geprüft und ausgeliefert; die Umstellung und jede neue
  Keycloak-Linie wendet der Betreiber einmal mit `deploy.sh --force` an.

## [v1.28.0](https://github.com/krt-profit/basetool/releases/tag/v1.28.0) - 2026-12-07

### Added

- **HTTP/3.** Basetool, Exchange-Gateway und Grafana antworten zusätzlich über HTTP/3 (QUIC).
  HTTP/1.1 und HTTP/2 sowie TLS 1.2 und 1.3 bleiben für ältere Clients erhalten.

### Changed

- **Abhängigkeiten.** Aktuelle Images für lego 5.9, blackbox-exporter 0.30, node-exporter 1.13.1,
  nginx 1.31.10 und Redis 8 sowie commons-lang3 3.22. Keine Änderung an Oberfläche oder
  Konfiguration.

- **Zertifikate.** Neue TLS-Zertifikate tragen einen ECDSA-P-384-Schlüssel, wie Let's Encrypt es
  jetzt empfiehlt; der Wechsel kommt mit der nächsten Verlängerung.

- **Build und CI.** Playwright 1.65.2, Checkstyle 14.5, shfmt 3.15, Node.js 26.14, Trivy 0.77,
  Redoc 3.3, ansible-core 2.22.1, Prettier 3.10.2, Stylelint 18.2 und glob 15.

### Removed

- **Betrieb: HAProxy entfällt.** Die Edge läuft im Netz des Hosts und erhält 80/443 über eine
  nftables-Umleitung. `EDGE_TRUSTED_PROXY`, `EDGE_GRAFANA_UPSTREAM_VERIFY`,
  `BASETOOL_UPSTREAM_CA_HOST_PATH` und `BASETOOL_GRAFANA_UPSTREAM_CERT_HOST_PATH` entfallen; neu
  ist `BASETOOL_INTERNAL_TLS_HOST_DIR` für die PEM-Zertifikate.

### Fixed

- **Deploy: kein falscher `DeployFailed` mehr bei einer Promotion.** Ein früher gesehener, längst
  beendeter Mischstand der `:stable`-Tags zählt nicht mehr gegen die nächste Promotion; die
  900-s-Frist läuft je gemischtem Satz neu.

- **Aufträge – Geld bewegen.** Lädt der Dialog nur die Bank-Konten neu, etwa nach der eigenen
  vorigen Buchung, erscheint der Hinweis „Auftrags- oder Halterstand hat sich geändert“ nicht mehr,
  und Speichern bleibt möglich. Er kommt nur noch, wenn sich die Kontoposition oder die Konten
  wirklich geändert haben.

- **Deploy und Promotion: ein `main`-Stand, der nur einen Teil der Images neu gebaut hat, lässt sich
  wieder ausrollen.** Die Ein-Release-Prüfung von `deploy.sh`, `promote.yml` und `promote-testing.yml`
  erkennt ein unverändert übernommenes Image an der Signatur seines `release-images`-Laufs statt an
  seinem Revisions-Label; eine abgebrochene Promotion fällt weiterhin auf. `promote-testing.yml`
  prüft das jetzt auch vor dem Verschieben von `:testing`.

### Security

- **Interne Verbindungen.** Alle Verbindungen zwischen den Diensten – Datenbanken, Redis, Keycloak
  und Monitoring eingeschlossen – laufen nur noch über TLS 1.3 mit P-384-Zertifikaten, und beide
  Seiten weisen sich mit einem Zertifikat aus. Jeder Dienst nimmt nur die Dienste an, die ihn
  aufrufen dürfen. Die interne CA gibt es nur noch während einer Zertifikatsausstellung.

## [v1.27.10](https://github.com/krt-profit/basetool/releases/tag/v1.27.10) - 2026-12-04

### Changed

- **aUEC-Aufträge: Kartellbank nur noch über Konten.** Persönliche Geldhalter halten nur Geld außerhalb
  der Bank. Eine Übergabe von ihnen an ein hinterlegtes Empfängerkonto wird eine Einzahlung auf dieses
  Konto. Ein hinterlegtes Konto gibt eine persönliche Übergabe per Umbuchung auf eine Kontoposition
  des Auftrags zurück. Übergaben an Personen, Zweckübergaben und Ausgleiche laufen ohne Bank.

- **aUEC-Aufträge: Bankhalter wählt nur das Bankpersonal.** Bei einer Auszahlung aus einem Bankkonto
  an einen Geldhalter wählt das Bankpersonal den zahlenden Bankhalter; andere Mitglieder senden die
  Auszahlung ohne Halter, und sie wartet auf die Bestätigung. Die Gebühr trägt das auszahlende Konto.

### Fixed

- **aUEC-Aufträge: Einzahlung in die Bank.** Eine Kollekte von einem Geldhalter und die Rückgabe
  einer persönlich erhaltenen Übergabe mit Kartellbank landen jetzt auf der Kontoposition des
  Auftrags statt bei einem persönlichen Geldhalter. Den empfangenden Bankhalter wählt das
  Bankpersonal beim Buchen.

## [v1.27.9](https://github.com/krt-profit/basetool/releases/tag/v1.27.9) - 2026-12-03

### Added

- **Star-Citizen-Links: Loot Verse.** Loot Verse (wo ein Item spawnt und mit welcher Chance, wer es dabeihat und wer es verkauft) steht unter „Datenbanken & Crafting" (REQ-UI-025).

- **Aufträge – Geld bewegen.** Mit der Kartellbank zahlt „An Auftraggeber übergeben“ Geld vom
  Auftragskonto auch an eine hinterlegte Person aus. Die Kartellbank wählt beim Buchen den
  Bankhalter, die Gebühr trägt das Kartellkonto.

### Changed

- **Aufträge – Geld bewegen.** Der Bankhalter wird automatisch gesetzt, wenn er durch den
  Geldhalter feststeht; ist dieser kein registrierter Bankhalter, sagt ein Hinweis das statt einer
  leeren Auswahl.

- **Aufträge – Geld bewegen.** Empfängerkonten zeigen ihren echten Kontonamen und „Zusätzlich
  bereitstellen“ erklärt sich über ein „?“.

- **Aufträge – Geldhalter.** Geldhalter mit 0 aUEC erscheinen weder in der Liste noch als
  abgebender Geldhalter; Namen mit Basetool-Konto stehen ohne Zusatz.

- **Aufträge – Geld bewegen.** Mit der Kartellbank nimmt „An Auftraggeber übergeben“ das Geld vom
  Auftragskonto und bucht es gebührenfrei auf das Empfängerkonto um; ein abgebender Geldhalter oder
  Bankhalter ist dafür nicht nötig.

- **Aufträge – Zahlungsempfänger.** Ein hinterlegtes Konto, dessen Namen du nicht sehen darfst,
  heißt „Hinterlegtes Empfängerkonto 1“, „… 2“ und so weiter statt nur „Kartellbank-Konto“.

### Fixed

- **UEX-Abgleich.** Ein kurzer Aussetzer bei UEX lässt den täglichen Abgleich nicht mehr scheitern:
  Ein abgebrochener Abruf wird nach einer kurzen Pause bis zu zweimal wiederholt. Bisher fehlten
  danach bis zum nächsten Lauf, also bis zu einen Tag lang, etwa die Raffinerie-Ausbeuten.

- **Oberfläche.** Ausgeblendete Elemente in Layout-Gruppen bleiben verborgen: „Zusätzlich
  bereitstellen“ im Dialog „Geld bewegen“ erscheint erst, wenn es etwas bereitzustellen gibt, und
  der Hinweis auf eine veraltete Missionsvorlage sowie der leere Blaupausen-Detailbereich zeigen sich
  nur noch, wenn sie gebraucht werden.

- **Admin-OTP-Rolle in Keycloak.** Das Backend hält die Keycloak-Rolle `Admin`, die beim Admin-Login
  den zweiten Faktor verlangt, wieder selbst aktuell. Bisher lehnte Keycloak jeden Abgleich mit 403
  ab, weil `backend-service` kein `view-realm` hat; der Alert `AdminOtpMarkerOutOfStep` blieb
  deshalb dauerhaft an. Der Abgleich nutzt jetzt nur noch `view-users` und `manage-users`.

- **Mitgliederverwaltung.** Hat ein Mitglied einen Anzeigenamen, stehen in der Liste beide Namen:
  der Anzeigename und darunter der Benutzername aus Keycloak. Die Bearbeiten-Seite zeigt den
  Benutzernamen schreibgeschützt.

- **Anzeigename.** Ein geleerter Anzeigename oder eine geleerte Beschreibung wird beim Speichern
  wieder entfernt, in der Mitgliederverwaltung wie im eigenen Profil. Dann erscheint wieder der
  Benutzername.

## [v1.27.8](https://github.com/krt-profit/basetool/releases/tag/v1.27.8) - 2026-12-02

### Fixed

- **Datenauskunft: Begründung eigener Geldkorrekturen.** Die Datenauskunft enthält jetzt den Grund,
  den du bei einer Korrektur eines aUEC-Geldvorgangs angegeben hast; Namen anderer Mitglieder darin
  werden entfernt. Den Grund, den ein anderes Mitglied angegeben hat, enthält sie nicht.

## [v1.27.7](https://github.com/krt-profit/basetool/releases/tag/v1.27.7) - 2026-12-02

### Added

- **Aufträge: automatische Bearbeiter und Staffelunterstützung.** Wer eine Kartellbank-Einzahlung in
  einen aUEC-Auftrag leistet, wird Bearbeiter, sobald die Bank sie bucht; wer eine Geldzusage
  einträgt, wird ebenfalls Bearbeiter. Gehört ein neuer Bearbeiter genau einer Staffel an, die den
  Auftrag unterstützen darf, tritt diese Staffel automatisch der Unterstützung bei.

### Changed

- **Lager: Geschütztürme aus dem Shop.** Geschütztürme, die ein Shop im Spiel verkauft, etwa die
  Gimbal-Halterungen VariPuck S2 bis S6, lassen sich jetzt im Lager einbuchen und an der
  Materialbörse anbieten. Fest verbaute Schiffstürme bleiben außen vor.

- **aUEC-Aufträge.** „aUEC bereitstellen“ und „Geld bewegen“ stehen deutlich als Hauptaktionen im
  Kopf der Geldübersicht. Geldhalter, Bankguthaben, Empfänger, Bankvorgänge und Verlauf haben ein
  einheitliches Zeilenlayout mit bündig ausgerichteten Buttons.

- **aUEC-Aufträge.** Die Übersicht markiert nur noch Geldhalter und Empfänger ohne Basetool-Konto.
  Bei Bankzahlungen entfällt das Häkchen „Der Spieler hat diese Zahlung geleistet“: Die Bestätigung
  durch die Kartellbank sichert die Zahlung ab.

- **aUEC-Aufträge.** Im Dialog „Geldvorgang korrigieren“ nennt jeder ursprüngliche Vorgang Zeit,
  Art und Geldhalter, sodass zwei gleich hohe Einzahlungen unterscheidbar sind. Beim Öffnen erscheint
  kein Fehler mehr.

- **Aufträge.** Die Staffelunterstützung steht in einer eigenen Box unter den Tabs, bei
  aUEC-Aufträgen also direkt unter den Bearbeitern.

- **aUEC-Aufträge: Kartellbank-Konten und Bank-Bearbeiter mit Namen.** Die Geldübersicht zeigt,
  wie viel auf welchem Kartellbank-Konto liegt, mit dem Kontonamen für alle, die das Konto sehen
  dürfen. Eine entschiedene Bankbuchung nennt, wer sie gebucht, abgelehnt, storniert oder
  rückgebucht hat.

- **aUEC-Aufträge: Korrekturen brauchen eine Begründung.** Wer einen Geldvorgang korrigiert, gibt
  einen Grund an (Pflichtfeld, höchstens 1000 Zeichen). Der Verlauf zeigt ihn bei der Korrektur,
  bei Umbuchungen zwischen Aufträgen auf beiden Seiten.

### Fixed

- **Exchange: gleichnamige Teile „nicht mehr im Spiel“.** Ein Teil, das der Katalog als „nicht
  mehr im Spiel“ führt, macht den Namen seines aktuellen Gegenstücks nicht mehr mehrdeutig. So
  findet VerseKit z. B. den „Exodus-10 Laser Beam“ wieder über seinen Namen.

- **Gegenstände doppelt.** Ein Gegenstand, dessen einziges UEX-Angebot noch an einem alten
  UEX-Eintrag hing (z. B. CF-557 Galdereen Repeater), erscheint nicht mehr zweimal in den Auswahllisten:
  Der UEX-Abgleich führt beide Einträge zusammen, Bestände und Preise ziehen mit um.

- **Gegenstandsauswahl.** Alte UEX-Einträge, deren einziges Listing UEX gelöscht hat und die weder
  die Spieldateien noch das SC Wiki führen, bieten die Auswahllisten nicht mehr an.

- **Weitere doppelte Gegenstände.** Unteranzüge, Bombenhalterungen, Flugklingen, Bergbaumodule und
  Kleidung, denen UEX einen anderen Hersteller oder eine andere Art zuschreibt als die Spieldateien,
  erscheinen nicht mehr zweimal: Der UEX-Abgleich führt sie mit dem Gegenstand aus dem Spiel
  zusammen, der seinen Hersteller aus den Spieldateien behält. UEX' Platzhalter „Unknown“ ersetzt
  keinen bekannten Hersteller mehr.

- **Gegenstände doppelt.** Ein alter UEX-Eintrag, dessen Angebot UEX gelöscht hat (z. B. PPB-116
  „Pepperbox“), wird mit dem gleichnamigen Gegenstand aus dem Spiel zusammengeführt; Bestände und
  Verweise ziehen mit um.

## [v1.27.6](https://github.com/krt-profit/basetool/releases/tag/v1.27.6) - 2026-12-02

### Fixed

- **Exchange-Servicedokument.** Hat ein Mitglied die aktuellen Nutzungsbedingungen noch nicht
  akzeptiert, antwortet `GET /exchange/v1` jetzt mit `403 TERMS_NOT_ACCEPTED` statt ohne
  `installationId`. Verbundene Anwendungen wie VerseKit können dem Mitglied so sagen, was zu tun
  ist, statt den Abgleich ohne Grund abzubrechen.

## [v1.27.5](https://github.com/krt-profit/basetool/releases/tag/v1.27.5) - 2026-12-02

### Changed

- **Nutzungsbedingungen.** Die Fassung vom 1. Dezember 2026 erklärt, wann verbundene Anwendungen gemeinsame Lager-, Auftrags- und Bankdaten einschließlich Namen und Freitext erhalten und welche Änderungen sich zurücknehmen lassen. Nach Auslieferung müssen Mitglieder der neuen Fassung einmal im Browser zustimmen.

### Fixed

- **Datenschutz.** Die Datenschutzerklärung nennt den E-Mail-Kanal für Betriebswarnungen und den externen Dienst für das Lebenszeichen. Sie erklärt außerdem, wie bereits installierte Versionen des eingestellten SC Extractors Importdaten verarbeiten. Die Datenauskunft in PDF und JSON nennt, welche gemeinsamen Daten verbundene Anwendungen erhalten können.

## [v1.27.4](https://github.com/krt-profit/basetool/releases/tag/v1.27.4) - 2026-12-01

### Added

- **Loaner-Matrix.** Das Basetool liest den RSI-Artikel „Loaner Ship Matrix“ einmal pro Woche und
  hebt jede Fassung auf. Auf der neuen Seite „Loaner-Matrix“ unter Stammdaten ordnen Admins jeden
  Text des Artikels Schiffstypen zu; eine Revision gilt als Ganzes, sobald alle ihre Texte geklärt
  sind, und zeigt vorher, wie viele Mitglieder Loaner bekämen oder verlören.

- **Loaner-Matrix: Paare und frühere Revisionen.** Admins schalten einzelne Paare zu oder ab und
  können eine frühere Revision wieder in Kraft setzen. Streicht eine Revision mehr als die Hälfte
  der Zeilen, wartet sie auf einen Admin, der davon per Hinweis und Benachrichtigung erfährt. Eine
  wartende Revision nennt neben jeder neuen und entfallenden Zeile die Paar-Einstellungen, die sie
  überflüssig macht.

- **Konzeptschiffe.** Jeder Schiffstyp zeigt seinen Status: „Konzeptschiff“ für ein Schiff, das RSI
  als nicht flugbereit führt, oder „Nicht im Spiel“. Admins legen in den Schiffsdaten je Typ fest,
  ob die Quellen entscheiden oder ob er ein Konzeptschiff oder flugbereit ist.

- **Hangar: Konzeptschiffe.** „Meine Schiffe“, der Hangar eines Mitglieds in der Administration und
  der Import nehmen Konzeptschiffe auf; sie sind immer gepledged und zählen in keiner
  Einsatzbereitschaft mit. Die Org-Einheit führt sie in einem eigenen Kasten „Nicht flugbereit“.

- **Hangar: Loaner.** Zu deinen Konzeptschiffen führt „Meine Schiffe“ die Loaner, die RSI laut
  Loaner-Matrix dafür verleiht, je Typ einmal, mit dem Chip „Loaner“ und dem Filter
  „Alle · Schiffe · Loaner“. Standort, Ausrüstung und Einheit stellst du selbst ein; ein Loaner
  endet, sobald keines deiner Schiffe ihn mehr gewährt.

- **Loaner ausblenden.** Einen Loaner, den du nicht nutzt, blendest du aus; er zählt dann nirgends
  mehr mit und wird keinem Einsatz angeboten, auch wenn er geht und wiederkommt. Admins können
  Loaner im Hangar eines Mitglieds ebenso bearbeiten und ausblenden; das Mitglied wird
  benachrichtigt.

- **Loaner in Org-Einheit, Schiffsdaten und Einsätzen.** Ein Loaner zählt in der Org-Einheit als
  Schiff seines Typs („davon n Loaner“), die Schiffsdaten zeigen in der Spalte „Loaner“, was jeder
  Typ gewährt, und einer Einheit kannst du den Loaner eines Teilnehmers zuteilen. Eine Einheit ohne
  Schiff zeigt „nur Typ“ und behält Typ und Namen, wenn ihr Loaner endet.

- **Benachrichtigung: Hangar vom Schiffskatalog geändert.** Du erfährst einmal je Änderung, welche
  deiner Schiffstypen als Konzeptschiff oder flugbereit gelten und welche Loaner du bekommst oder
  verlierst; die Benachrichtigung lässt sich stummschalten.

- **Hangar-Import: Loaner.** Ein CCU-Game-Export führt Loaner wie eigene Schiffe; der Import fragt
  je möglichem Loaner, ob er ihn überspringen oder als eigenes Schiff importieren soll. Schiffe, die
  ein früherer Import aus Loanern angelegt hat, nennt er zum Löschen, und bekommst du später Loaner
  eines solchen Typs, erfährst du es per Benachrichtigung. Wer mit CCU Game importiert hat, sollte
  einmal neu importieren.

- **Datenaustausch: Loaner.** Verbundene Anwendungen lesen den Status jedes Schiffstyps, deine
  Loaner und die Loaner-Matrix und ändern Standort, Ausrüstung, Einheit und Ausblenden deiner
  Loaner; jede Änderung lässt sich unter „Verbundene Anwendungen“ zurücknehmen. Bestehende
  Freigaben decken das ab. Will eine Anwendung viele Loaner auf einmal ausblenden, zeigt die
  Bestätigung, welche Loaner-Typen es trifft.

- **Datenauskunft.** Die Datenauskunft führt deine Loaner in einem eigenen Abschnitt.

- **Hangar während einer Katalog-Aktualisierung.** Ändert gerade eine Katalog-Aktualisierung die
  Loaner, wartet eine Schiffsänderung höchstens kurz und meldet sonst „Der Katalog wird gerade
  aktualisiert …“, ohne etwas zu speichern; ein P4K-Import hält den Hangar nicht mehr auf.
  Verbundene Anwendungen erhalten dafür den Fehler `HANGAR_LOANERS_BUSY`.

- **Hangar des Mitglieds.** Die Admin-Ansicht `/admin/members/{id}/hangar` hat jetzt die Suche nach
  Schiffstyp oder Hersteller aus „Meine Schiffe“; sie filtert die Liste samt Zählern ohne Neuladen
  und bleibt beim Blättern erhalten. „Filter zurücksetzen“ leert die Filter ebenfalls ohne Neuladen.

### Changed

- **Betrieb.** Die Freigabe nach `stable` vergleicht vorab die Host-Skripte der neuen Version mit
  denen der laufenden. Ändert sich eines, hält sie vor der Freigabe an, bis bestätigt ist, dass die
  Skripte auf beiden Servern installiert sind. So bleibt ein Update nicht mehr unbemerkt am Server
  hängen.

- **Einsätze: Konzeptschiffe.** Ein Konzeptschiff kommt in keinen Einsatz, keine Einsatzvorlage und
  keinen Profitrechner, auch wenn die Spieldateien es kennen, etwa die Javelin. Wird ein Typ zum
  Konzeptschiff oder stellst du ein Schiff darauf um, fällt es aus geplanten und laufenden
  Einsätzen, und die Einsatzleitung erfährt die Lücke.

- **Benachrichtigungsregeln.** Das Ereignis „Gelöschtes Schiff fällt aus einem Einsatz“ heißt
  „Zugeteiltes Schiff fällt aus einem Einsatz“ und nennt den Grund; bestehende Regeln und
  Stummschaltungen gelten weiter.

- **Datenaustausch: Konzeptschiffe.** Verbundene Anwendungen können Schiffe eines Konzepttyps
  anlegen; eine andere Herkunft als Pledge oder einen Typ, den kein Mitglied halten darf, lehnt der
  Abgleich nur für dieses Schiff ab. Schiff-Änderungen melden, wie viele Loaner dazukamen oder
  wegfielen.

- **Blueprint-Import.** Manuelle Namenszuordnungen gelten zunächst nur für das jeweilige Mitglied. Die Katalogverwaltung sieht, wer eine Zuordnung vorgeschlagen hat und wie viele Mitglieder sie verwenden, und kann sie für alle freigeben.

- **Aufträge.** Die Detailseite eines Item-Auftrags fragt die Blueprint-Besitzer nur noch ab, wenn
  du sie sehen darfst. Für alle anderen entsteht dabei kein abgewiesener Zugriff mehr im Protokoll.

- **Schnellzugriff.** Blueprints sucht der Schnellzugriff nur noch, wenn du die Blueprint-Übersicht
  öffnen darfst; das Präfix `blueprint:` erscheint auch nur dann.

- **Betrieb.** Routinemeldungen loggen leiser: der abgewiesene `POST` eines anonymen Scanners an das
  Ingest-Gateway und die täglich gleichen UUID-Abweichungen des UEX-Item-Syncs stehen auf DEBUG, der
  Sync meldet die Anzahl einmal pro Lauf als WARN.

### Removed

- **Hangar: kein Produktionsstatus je Schiff.** Der Import der Hangar-Extension-JSON liest den
  Status eines Schiffs nicht mehr, und die Hangar-Listen zeigen ihn nicht mehr. Ob ein Schiff
  flugbereit ist, zeigt allein sein Schiffstyp, etwa „Konzeptschiff“.

### Fixed

- **Monitoring.** `AcmeRenewalFailing` löst sich auf, sobald eine Zertifikatserneuerung wieder
  gelingt. Bisher meldete der Alarm nach einer erfolgreichen Erneuerung noch bis zu 26 Stunden
  weiter Fehler, weil er nur die gescheiterten Läufe zählte.

- **Deployment.** Ändert ein Release das Skript des ACME-Clients, startet das Deployment den
  Container `acme` neu, damit die neue Fassung sofort läuft. Bisher lief die alte Schleife weiter,
  bis `acme` aus einem anderen Grund neu startete.

- **Open-Source-Lizenzen.** Die Seite nennt jetzt auch Keycloak, das OpenJDK und die Red-Hat-Basis
  des öffentlichen Sandbox-Keycloak-Images sowie alle Lizenzen der Alpine-Pakete. Die Wartungsseite
  steht bei Lato als weiterer Einsatzort.

- **Open-Source-Lizenzen.** Die Seite listet nur noch Bibliotheken, die tatsächlich in den Images
  stecken. Entwicklungswerkzeuge und leere Starter-Pakete von Spring Boot fallen weg.

- **Einsatzvorlagen.** Ein Einsatz aus einer Vorlage scheitert nicht mehr an einer Einheit, deren
  Schiffstyp Einsätze nicht mehr nehmen: Die Einheit kommt ohne Typ ins Formular, mit dem Hinweis
  „Typ nicht wählbar“, und der Vorlagen-Editor zeigt den Typ mit Namen und Chip.

- **Blueprint- und Hangar-Import.** Eine Datei mit einem Eintrag im falschen Format wird jetzt als
  nicht lesbar abgelehnt statt mit einem allgemeinen Serverfehler.

- **Hangar.** Führt ein Admin zwei Konten zusammen, aktualisieren sich offene Seiten „Meine
  Schiffe“, der Admin-Hangar beider Konten und die Einheitenübersichten der übertragenen Schiffe
  ohne Neuladen.

- **Einsatzvorlagen.** „Als Vorlage speichern“ scheitert nicht mehr an einer Einheit, deren
  Schiffstyp Einsätze nicht mehr nehmen: Die Einheit kommt ohne Typ in den Editor, mit dem Hinweis
  „Typ nicht wählbar“ und dem Namen des Typs.

- **Item-Verwaltung.** Blendet ein anderer Admin ein Item als nicht erhältlich aus oder bietet es
  wieder an, lädt eine offene Item-Liste die Änderung sofort nach.

- **Schiffsdaten.** Blendet ein Admin einen Schiffstyp oder Hersteller aus oder wieder ein, zeigen
  die Auswahllisten in Hangar, Missionen und Vorlagen die Änderung sofort statt erst nach bis zu
  sechs Stunden, und offene Hangar-Seiten laden neu.

- **Verbundene Anwendungen.** Scheitert ein Schreibvorgang einer Anwendung daran, dass gerade ein
  anderer dieselben Einträge hält, etwa dieselben Raffinerieaufträge, oder an der Umzugssperre eines
  Patchwechsels, kommt ihre Wiederholung jetzt wirklich beim Basetool an. Bisher bekam die
  Anwendung eine Stunde lang dieselbe Ablehnung zurück.

- **Schiffsdaten.** Blendet ein Admin einen Schiffstyp oder Hersteller aus oder wieder ein, zeigen
  offene Schiffsdaten-Seiten die Änderung in der Schiffstyp-Liste und der Herstellertabelle ohne
  Neuladen; eine Suche in der Herstellertabelle bleibt erhalten.

- **Einsatzvorlagen.** Auch ein nach dem Neuladen wiederhergestellter Entwurf zeigt bei einer
  Einheit ohne wählbaren Schiffstyp den Hinweis „Typ nicht wählbar“, im Vorlagen-Editor wie beim
  Anlegen eines Einsatzes.

- **Item-Verwaltung.** Fügt ein P4K-Import Items hinzu, ändert oder mustert er welche aus, lädt eine
  offene Item-Liste die Änderung sofort nach.

- **Schiffsdaten.** Blendet ein Admin einen Schiffstyp oder Hersteller aus oder ein, zeigt seine
  eigene Seite die Liste bzw. die Herstellertabelle sofort neu, statt die Änderung hinter
  „Updates verfügbar" zurückzuhalten.

- **Item-Verwaltung.** Blendet ein Admin unter „Zu prüfen“ des P4K-Imports ein Item aus, lädt eine
  offene Item-Liste die Änderung sofort nach.

- **Aufträge.** Eine Prioritätsänderung schreibt keine Hibernate-Warnung „Narrowing proxy to class
  …Squadron“ mehr ins Backend-Log: Die ausführende Staffel einer Übergabe ist als Org-Einheit
  gemappt, sodass dieselbe Einheit innerhalb einer Anfrage nur noch ein Objekt ist.

### Security

- **Öffentliche Seiten.** Wer nicht angemeldet ist, sieht keine Versionsnummer mehr und keine Links
  zu Handbuch, Forum-Changelog, Forumdiskussion und GitHub. Nach der Anmeldung ist alles wie gewohnt
  da.

- **Betrieb.** Das Admin-Login von Keycloak ist aus dem Internet nicht mehr erreichbar, und Grafana
  gibt vor der Anmeldung weder Messwerte noch seine Version heraus. Server-Antworten verraten weniger
  über die eingesetzte Software.

- **Betrieb.** Die Restic-Beispiele im Backup-Handbuch lesen die Zugangsdatei jetzt erst im
  Restic-Prozess. Das Repository-Passwort steht damit nicht mehr in der Befehlszeile, die `sudo`
  und auditd protokollieren. Zusätzlich maskiert das Monitoring Passwort-, Secret- und
  Token-Zuweisungen in den Host-Auth- und Audit-Logs, bevor sie in Loki landen.

- **Betrieb.** Die Freigabe nach `stable` löst die fünf Images einer Version jetzt einmal zu festen
  Digests auf. Scan, Freigabe, Signaturprüfung und Umtaggen arbeiten nur noch mit dieser Liste. Ein
  während der Freigabe verschobener Tag kann so kein ungeprüftes Image mehr nach `stable` bringen.

- **Konten.** Ein in Keycloak deaktiviertes Konto bleibt im Basetool gesperrt, sobald der
  Benutzerabgleich die Sperre gesehen hat. Ein noch gültiges älteres Login hebt sie nicht mehr auf,
  und zwischengespeicherte Rechte verfallen sofort. Nach einer Wiederfreischaltung in Keycloak
  stellt „Jetzt synchronisieren“ den Zugang direkt wieder her.

- **Einsätze.** Ein Einsatz liefert von seiner Operation nur noch Namen und ID. Beschreibung,
  Status, Eigentümer und Zeitstempel der Operation sieht nur, wer die Operation selbst öffnen darf;
  bisher kamen sie mit Einsatzliste und Einsatzdetails auch bei Mitgliedern anderer Einheiten an.

- **Live-Aktualisierung.** Geschützte Live-Räume, etwa Bankverwaltung, Mitglieder oder
  Admin-Übersicht, nimmt eine Verbindung nur noch mit gültigem, befristetem Login auf. Ein Logout oder
  das Ende der Sitzung schließt offene Live-Verbindungen sofort. Entzogene Rollen greifen damit
  spätestens nach fünf Minuten auch in offenen Tabs.

- **Protokolle.** Importe, Formulare und die Exchange-Schnittstelle schreiben deine Eingaben nicht
  mehr in die Server-Protokolle. Bei einer unlesbaren Datei steht dort nur noch, an welcher Stelle
  sie nicht lesbar war, nie ihr Inhalt.

- **Admins.** Das Basetool pflegt die Keycloak-Rolle, die bei der Anmeldung einen zweiten Faktor
  verlangt, jetzt selbst: Wer im Basetool Admin wird oder es nicht mehr ist, bekommt sie automatisch
  zugewiesen oder entzogen, und der tägliche Abgleich korrigiert Abweichungen. Bisher musste das von
  Hand geschehen, und ein vergessener Eintrag ließ einen Admin ohne zweiten Faktor herein.

- **Discord-Anmeldung.** Die Mitgliedschaftsprüfung schickt das Discord-Token nur noch an
  `https://discord.com`, und auch die Profilabfrage liest höchstens 64 KiB, Fehlerantworten
  eingeschlossen.

- **Proxy-Protokolle ohne Suchbegriffe.** Fehlermeldungen des Proxys schreiben Suchbegriffe,
  Übergabe-IDs und Anmeldecodes aus der Adresse nicht mehr mit, sondern nur noch `?***`.

- **Uploads nur so groß wie nötig.** Der Proxy nimmt pro Bereich nur noch so große Anfragen an, wie
  dort gebraucht werden: 65 MB für den P4K-Import, 9 MB für Schiffs- und Blueprint-Importe, 3 MB
  für den Raffinerie-Import, sonst 2 MB. Auch der Blueprint-Import im Admin-Bereich lehnt Dateien
  über 8 MB ab.

- **Anmeldung nur über die eigene Adresse.** Weitergeleitete Adress- und Portangaben kommen nur noch
  vom Proxy selbst; nach Anmeldung und Abmeldung führt Keycloak nur noch zur genauen
  Rücksprungadresse der Web-App zurück.

- **Ankaufbericht.** Neben dem CSV-Download steht ein Hinweis: Importiere die Datei in der
  Tabellenkalkulation über den Importdialog als Text, statt sie direkt zu öffnen, sonst können
  einzelne Werte als Formel gelesen werden. Die Datei selbst bleibt unverändert.

- **Blueprint-Import.** Eine Datei mit einem Namen über 255 Zeichen wird mit einer Meldung
  abgelehnt. Bei sehr vielen unbekannten Namen sucht der Import nur für die ersten 500 nach
  Vorschlägen; die übrigen erscheinen unter „Nicht zugeordnet" und lassen sich dort von Hand
  zuordnen.

- **Administration nur mit zweitem Faktor.** Administrationsrechte gelten nur noch nach einer
  Anmeldung mit Einmalcode. Wer sich ohne ihn angemeldet hat, behält seine übrigen Rechte und sieht
  einen Hinweis mit „Mit zweitem Faktor anmelden“.

- **Datenbank-Logins.** Backend und Keycloak melden sich an ihrer Datenbank nicht mehr als
  Superuser an, sondern mit einer eigenen Rolle ohne Sonderrechte, der nur ihre eigene Datenbank
  gehört. Ein kompromittierter Dienst kann damit keine Rollen anlegen, keine fremden Datenbanken
  lesen und keine Programme im Datenbank-Container starten.

- **Backend-Datenbanklogin ohne Schemarechte.** Das laufende Backend meldet sich mit einer eigenen
  Rolle an, die nur Daten lesen und schreiben darf und keine Tabelle besitzt; die
  Datenbankmigrationen laufen vor jedem Start des Backends in einem eigenen, kurzen Schritt mit der
  Eigentümerrolle. Ein kompromittiertes Backend kann damit keine Tabellen mehr ändern oder löschen.

- **Geldaufträge.** Nach einem Verbindungsabbruch kannst du einen abgesendeten Geldvorgang in derselben Anmeldung bis zu eine Stunde lang wieder aufnehmen. Betrag und Empfänger bleiben dabei auf dem Server.

## [v1.27.3](https://github.com/krt-profit/basetool/releases/tag/v1.27.3) - 2026-11-30

### Added

- **Monitoring.** Neuer Alarm `AlertmanagerConfigNotRendered`: Er meldet, wenn der laufende
  Alertmanager nicht mit dem Konfigurations-Template des eingespielten Releases gerendert wurde.
  Eine solche veraltete Konfiguration hatte eine einzelne Zertifikatswarnung pro Prüf-Job jede Stunde
  per Mail verschickt.

### Changed

- **Monitoring.** Ein weiterhin offener kritischer Alarm wird nur noch einmal am Tag per Mail
  wiederholt, mit allen betroffenen Zielen in einer Mail; Warnungen kommen einmal beim Auslösen und
  einmal bei der Entwarnung. Alarme gehen nur noch per Mail, die Discord-Benachrichtigung entfällt.

- **Build.** Gradle auf 9.9.3 aktualisiert.

- **Logging.** Das Backend schreibt die Antwort `403 NOT_BANK_STAFF` der Bank-Warteschlange für
  verbundene Anwendungen nur noch auf `DEBUG`. Ein Client wie VerseKit, bei dem die Warteschlange
  eingeschaltet ist, stellt diese Frage bei jedem Sync, für ein Mitglied ohne Bankrolle also alle
  fünf Minuten. Gezählt wird die Antwort weiterhin in `basetool_exchange_bank_refused_total`.

- **Abhängigkeiten.** Flyway 13.13, Bucket4j 8.23, semver4j 6.1, springdoc 3.2.1 und
  commonmark 0.33 sowie aktuelle Images für Grafana 13.3.2, Loki 3.7.11, Alertmanager 0.35.1,
  redis_exporter 1.99, lego 5.8.1, nginx 1.31.10, PostgreSQL 18 und Redis 8. Keine Änderung an
  Oberfläche oder Konfiguration.

- **Build und CI.** OpenAPI Generator 7.28, Spotless 8.12, SpotBugs-Plugin 6.5.15, Ruff 0.17.6,
  Redoc 3.2, zizmor 1.33, ansible-lint 26.11.1, Stylelint 18.1 und ESLint 10.16.

- **Datenexport.** Die Zeitpunkte im Verlauf von Materialzusagen und -lieferungen stehen als Datum
  und Uhrzeit (ISO 8601, UTC) statt als Sekundenzahl.

### Fixed

- **Zertifikatserneuerung.** Der ACME-Client fordert bei der Erneuerung nur noch die Hosts aus
  `ACME_HOSTS` an. Bisher hingen die stillgelegten Namen `api.` und `keycloak.` aus dem alten
  Zertifikat mit dran, sodass jede Erneuerung scheiterte und das öffentliche Zertifikat auf den
  Ablauf zulief.

- **Monitoring.** `AcmeRenewalFailing` schlägt bei einer gescheiterten Erneuerung wieder an; die
  Regel suchte nach einer Log-Zeile, die der ACME-Client nicht mehr schreibt.

- Refreshing a Discord login denial keeps the explanation visible and avoids a misleading Keycloak error.

- **Monitoring.** Der einzelne Alertmanager startet ohne HA-Cluster-Modus und schreibt keine
  `dropping messages because too many are queued`-Warnungen mehr ins Log.

- **Monitoring.** `ClientErrorSpike` zählt bei CSP-Verstößen nur noch die unseres eigenen Codes.
  Stylesheets und Trusted-Types-Policies, die eine Browser-Erweiterung ohne Quelldatei in die Seite
  einschleust, lösten den Alarm bisher schon über den Browser eines einzelnen Mitglieds aus.

### Security

- **P4K-Import.** zstd-jni 1.6.0 schließt CVE-2026-124851: Beim Entpacken manipulierter
  zstd-Daten konnte nicht initialisierter Speicher sichtbar werden. Der P4K-Import entpackt die
  Spieldateien über genau diesen Weg.

## [v1.27.2](https://github.com/krt-profit/basetool/releases/tag/v1.27.2) - 2026-11-27

### Added

- **Datenauskunft mit allen Pflichtangaben.** PDF und JSON nennen jetzt zu jedem Abschnitt Zweck,
  Rechtsgrundlage, Speicherdauer und Herkunft der Daten, dazu die Empfänger, deine Rechte, die
  zuständige Aufsichtsbehörde und – bei Anmeldung über Discord – die Übermittlung in die USA. Unter
  „Nicht enthalten" steht jetzt, dass wir Betriebsprotokolle, die Daten des Anmeldedienstes und die
  E-Mails zu deinem Konto auf Anfrage zusammenstellen.

- **Datenauskunft: eigene Handlungen.** Der Export (PDF und JSON) enthält jetzt auch, was du an
  Einträgen anderer Mitglieder oder der Organisation getan hast: entschiedene Registrierungen und
  Löschanträge, Buchungen, Entscheidungen, Freigaben und Berechtigungen in der Kartellbank, deine
  Handlungen in Ankauf, Spenden, Aufträgen und Operationen sowie gestartete Katalog-Importe und
  Patch-Wechsel. Die jeweils betroffene Person steht nicht darin.

### Changed

- **Datenschutzerklärung präzisiert.** Sie nennt jetzt, dass Aufträge zum Import des Spielkatalogs
  mit der Kennung des startenden Administrators 7 Tage nach dem Start gelöscht werden, und führt
  die Standard-Baupläne bei den Verwaltungsvorgängen auf, die nach einer Kontolöschung ohne Namen
  erhalten bleiben.

### Fixed

- **Datenauskunft vollständig.** Der Export (PDF und JSON) enthält jetzt auch die Pledge-Angaben
  im Hangar, Erze und Erträge der Raffinerieaufträge, Buchungsbeträge und Verwahrer-Buchungen der
  Kartellbank, Crew-Einteilungen, Finanzeinträge und Auszahlungsvermerke aus Einsätzen und
  Operationen, Lieferungen, Abrechnungen und Tranchen im Ankauf, Lager-Reservierungen und
  angelernte Import-Namen. Eine neue Prüfung im Build lässt keine Spalte der eigenen Daten mehr
  ohne Entscheidung durch.

- **Datenauskunft: Übertragbarkeit richtig markiert.** Als übertragbar (Art. 20) gelten nur noch
  Daten, die du selbst angegeben hast und die wir auf Grundlage der Nutzungsbedingungen
  verarbeiten. Bankanträge, die Ernennung als Handelsbeauftragter, die aUEC-Geldvorgänge und der
  Kontostatus (Rang, Freigabe, Discord-Daten) stehen jetzt nur unter dem Auskunftsrecht; die
  PDF-Spalte heißt „Dein Recht".

- **Kontolöschung wirkt dauerhaft.** Ein gelöschtes Konto kann nicht mehr über eine noch gültige
  Anmeldung, den nächtlichen Abgleich oder das Einspielen einer Sicherung zurückkommen: Eine
  Sperrliste hält 12 Monate fest, welche Konten gelöscht wurden, und ein täglicher Lauf löscht
  zurückgekehrte Konten erneut. Beim Löschen enden auch die Sitzungen im Tool.

- **Namen auf Antrag auch aus Benachrichtigungen entfernt.** Wer im Löschantrag die Entfernung des
  Spielernamens wünscht, verschwindet nun auch aus den Benachrichtigungen anderer Mitglieder.

- **Feste Frist für Namen gelöschter Konten.** Der Name eines gelöschten Kontos in der Buchungshistorie
  und im Register der Kontoinhaber sowie seine Kennung in Verwaltungsvorgängen werden 3 Jahre nach
  dem Vorgang entfernt; die Datenschutzerklärung nennt Sperrliste und Fristen.

### Security

- **Die Signaturprüfung der Container-Images läuft mit cosign 3.1.6.** Build, Freigabe und Deploy
  nutzen dieselbe Version; als Signatur zählt nur noch, was `cosign sign` erzeugt hat, kein anderer
  signierter Anhang. Auf dem Server wird das Programm beim nächsten Ansible-Lauf ausgetauscht.

## [v1.27.1](https://github.com/krt-profit/basetool/releases/tag/v1.27.1) - 2026-11-26

### Added

- **Mein Lager.** Sind Einträge markiert – einzeln, ein ganzes Material oder über „Alle
  markieren“ –, zeigt die Summenzeile den geschätzten Verkaufswert nur dieser Auswahl
  („Geschätzter Verkaufswert (Auswahl)“). Ohne Markierung steht dort wieder der Wert der Ansicht.

### Fixed

- **Hinweise („?").** Die Hinweis-Blase wird nicht mehr am Rand einer Tabelle oder eines Dialogs
  abgeschnitten, etwa beim geschätzten Verkaufswert in „Mein Lager"; ist oben kein Platz, öffnet sie
  sich unter dem Fragezeichen.

- **Datenexport.** Das PDF nennt den Abschnitt mit deiner Preisbasis für den Verkaufswert im Lager
  beim Namen statt mit seinem internen Schlüssel.

- **Lager.** Auf dem Handy und Tablet zerbricht der Ort eines gestohlenen Stacks neben dem Chip
  „Gestohlen" nicht mehr in einzelne Buchstaben, und kein Chip ragt mehr in die Nachbarspalte:
  Chips stehen dort unter dem Namen.

## [v1.27.0](https://github.com/krt-profit/basetool/releases/tag/v1.27.0) - 2026-11-26

### Added

- **Aufträge im Datenaustausch.** Admins schalten auf der Seite „Verbundene Anwendungen" Aufträge
  und getrennt davon Auftragsänderungen für verbundene Anwendungen ein oder aus. Beide sind zunächst
  ausgeschaltet: Anwendungen lesen und ändern Aufträge erst, wenn die Administration sie freigibt.

- **Verbundene Anwendungen.** Eine zugelassene Anwendung kann mit der neuen Fähigkeit „Aufträge der
  eigenen Einheiten und eigene Bearbeitungen lesen" die Aufträge der Einheiten lesen, denen du direkt
  angehörst, und die Aufträge, die du bearbeitest – mit Fortschritt, Kontakt, Kommentar und den
  Namen der Bearbeiter, nie mit Haltern, Beträgen pro Person oder Bankdaten. Wer seinen Namen
  zurückhält, fehlt bei den Bearbeitern.

- **Verbundene Anwendungen.** Eine Anwendung mit „Aufträge der eigenen Einheiten und eigene
  Bearbeitungen lesen" hält deine Auftragsliste nach dem ersten Abruf aktuell, ohne sie jedes Mal
  ganz neu zu laden. Ein Auftrag, den du nicht mehr siehst – weil keine deiner Einheiten mehr
  beteiligt ist, du eine Einheit verlassen hast oder er gelöscht wurde –, verschwindet aus ihr, ohne
  dass sie erfährt, warum oder durch wen.

- **Verbundene Anwendungen.** Mit der neuen Fähigkeit „Als Logistiker aUEC-Aufträge anlegen,
  stornieren und ändern" kann eine zugelassene Anwendung für dich aUEC-Aufträge im Namen einer
  Einheit anlegen, der du direkt angehörst und deren Logistiker du bist; zuständig ist eine
  Profit-Einheit. Ein solcher Auftrag läuft wie ein im Basetool angelegter – mit denselben Prüfungen
  und Benachrichtigungen –, und Geld bewegt sich weiter nur im Basetool.

- **Administration.** Das Audit-Log führt das Anlegen und Stornieren eines Auftrags sowie die
  Änderung seines Zielbetrags oder Kommentars über eine verbundene Anwendung als eigene
  Ereignistypen, den Kommentar ohne Text, mit der Anwendung im Client-Filter.

- **Aufträge.** Ein Auftrag, den eine verbundene Anwendung angelegt hat, trägt in der Übersicht
  neben der Nummer und im Kopf der Detailseite den Hinweis „über <Anwendung>". Einträge im
  Zielbetragsverlauf und der Kommentar zeigen dasselbe, solange sie zuletzt über eine Anwendung
  kamen; ändert jemand den Kommentar im Basetool, verschwindet der Hinweis am Kommentar.

- **Benachrichtigungen.** Die Benachrichtigungen über einen neuen, geänderten oder stornierten
  Auftrag nennen die Anwendung, wenn die Änderung über eine verbundene Anwendung kam.

- **Verbundene Anwendungen.** Eine zugelassene Anwendung kann für dich einen aUEC-Auftrag
  stornieren, den eine Einheit beauftragt hat, der du direkt angehörst und deren Logistiker du bist –
  solange er offen oder in Bearbeitung ist und noch kein Geld für ihn angenommen wurde. Die
  Stornierung läuft wie im Basetool, die Benachrichtigung nennt die Anwendung; wieder öffnen lässt
  sich der Auftrag nur im Basetool.

- **Verbundene Anwendungen.** Eine zugelassene Anwendung kann für dich den Kommentar eines
  aUEC-Auftrags ändern, den eine Einheit beauftragt hat, der du direkt angehörst und deren Logistiker
  du bist – nicht bei einem stornierten Auftrag. Der Kontakt bleibt unberührt, der Kommentar zeigt
  „über <Anwendung>", bis er im Basetool geändert wird, und die Benachrichtigung nennt die Anwendung.

- **Verbundene Anwendungen.** Eine zugelassene Anwendung kann für dich den Zielbetrag eines aUEC-Auftrags
  ändern, den eine Einheit beauftragt hat, der du direkt angehörst und deren Logistiker du bist –
  höher oder niedriger, aber nur über dem bereits netto übergebenen Betrag, solange der Auftrag offen
  oder in Bearbeitung ist. Der Verlauf und die Benachrichtigung nennen die Anwendung; abschließen
  lässt sich der Auftrag weiterhin nur im Basetool.

- **Verbundene Anwendungen.** VerseKit ist ab Basetool 1.27.0 für das Lesen deiner Aufträge und für das Anlegen, Stornieren und Ändern von aUEC-Aufträgen als Logistiker freigegeben. Die Aufträge erscheinen dort, sobald VerseKit sie einbaut und die Administration sie freischaltet.

- **Übergaben.** Material- und Item-Übergaben halten fest, welches Mitglied der bearbeitenden
  Einheit übergeben hat: Der Übergabe-Dialog bietet die aktiven Mitglieder der Einheit zur Auswahl
  (vorbelegt mit dir), die Übergabetabellen zeigen eine Spalte „Übergebender" und das
  Übergabeprotokoll-PDF eine Zeile „Übergebender (Handle)". Ältere Übergaben zeigen dort „-".

- **Hinweis während eines Updates.** Ist das Basetool während eines Updates kurz nicht erreichbar,
  zeigt jede offene Seite einen Hinweis: Deine Eingaben bleiben auf der Seite, bitte nicht neu laden.
  Sobald das Basetool wieder antwortet, sagt der Hinweis, dass du jetzt speichern kannst. Statt
  „Speichern fehlgeschlagen“ erscheint in dieser Zeit nur dieser Hinweis.

- **Raffinerieaufträge.** Ungespeicherte Eingaben beim Anlegen eines Raffinerieauftrags bleiben im
  Tab erhalten: Nach einem Neuladen oder einer erneuten Anmeldung bietet das Formular sie zum
  Wiederherstellen an, Materialzeilen eingeschlossen. Schließt du den Tab, sind sie weg.

- **Warenaufträge.** Ungespeicherte Eingaben beim Anlegen eines Material-, Item- oder
  aUEC-Auftrags bleiben im Tab erhalten: Nach einem Neuladen bietet das Formular sie zum
  Wiederherstellen an, mit allen Zeilen und im richtigen Auftragstyp.

- **Einsätze.** Ungespeicherte Eingaben beim Anlegen eines Einsatzes bleiben im Tab erhalten: Nach
  einem Neuladen bietet das Formular sie zum Wiederherstellen an, mit Terminen, Zielen, Ablauf,
  Einheiten, Frequenzen und der gewählten Vorlage.

- **Lager.** Ungespeicherte Eingaben beim Einbuchen ins eigene oder ins globale Lager bleiben im Tab
  erhalten: Nach einem Neuladen bietet das Formular sie zum Wiederherstellen an, mit Material- oder
  Gegenstandsmodus und den Zuordnungen zu Aufträgen und Einsätzen.

- **Einsätze.** Ungespeicherte Eingaben beim Anlegen einer Missionsvorlage bleiben im Tab erhalten:
  Nach einem Neuladen öffnet sich der Vorlagen-Editor und bietet sie zum Wiederherstellen an, mit
  den gewählten Bestandteilen, Zielen, Ablauf, Einheiten und Frequenzen.

- **Raffinerie.** Ungespeicherte Änderungen an einem bestehenden Raffinerie-Auftrag bleiben im Tab
  erhalten und werden nach einem Neuladen angeboten. Hat jemand den Auftrag inzwischen geändert,
  sagt das Angebot es, und Speichern lehnt überschneidende Änderungen ab, statt sie zu
  überschreiben.

- **Einsätze.** Ungespeicherte Änderungen beim Bearbeiten eines Einsatzes bleiben im Tab erhalten:
  Nach einem Neuladen öffnet sich der Bearbeiten-Bereich und bietet sie an. Hat jemand den Einsatz
  inzwischen geändert, sagt das Angebot es; Änderungen an einem anderen Abschnitt bleiben beide
  erhalten, überschneidende lehnt das Speichern ab.

- **Mitglieder (Admin).** Ungespeicherte Änderungen beim Bearbeiten eines Mitglieds bleiben im Tab
  erhalten und werden nach einem Neuladen angeboten. Hat jemand das Mitglied inzwischen gespeichert,
  sagt das Angebot es, und Speichern lehnt die wiederhergestellten Änderungen ab, statt seine zu
  überschreiben.

- **Profil.** Ungespeicherte Änderungen in den Abschnitten des Profils bleiben im Tab erhalten und
  werden nach einem Neuladen je Abschnitt angeboten. Hat sich ein Abschnitt inzwischen geändert,
  sagt das Angebot es, und Speichern lehnt die wiederhergestellte Änderung ab, statt etwas zu
  überschreiben.

- **Bank.** Ein halb ausgefüllter Dialog „Kontobewegung“ oder ein Antrag einer Org-Einheit bleibt im
  Tab erhalten, auch nach dem Schließen. Nach einem Neuladen bietet die Seite ihn oben an;
  „Wiederherstellen“ öffnet den Dialog wieder und füllt ihn aus.

- **Versorgung.** Ein halb ausgefüllter Bedarf, eine Spende, eine Spende aus dem Lager oder eine
  erfasste Spende bleibt im Tab erhalten. Nach einem Neuladen bietet die Seite die Eingaben oben an;
  „Wiederherstellen“ öffnet den Dialog wieder und füllt ihn aus.

- **Ankauf.** Ein halb ausgefüllter neuer Partner oder ein neues Geschäft bleibt im Tab erhalten.
  Nach einem Neuladen bietet die Seite die Eingaben oben an; „Wiederherstellen“ öffnet den Dialog
  wieder und füllt ihn aus.

- **Einsätze.** Ein halb ausgefüllter neuer Teilnehmer, eine neue Einheit oder ein neuer
  Finanzeintrag bleibt im Tab erhalten. Nach einem Neuladen bietet die Seite die Eingaben oben an;
  „Wiederherstellen“ öffnet den Dialog wieder und füllt ihn aus.

- **Aufträge.** Eine halb ausgefüllte Übergabe von Material oder Items bleibt im Tab erhalten. Nach
  einem Neuladen bietet die Seite sie oben an; „Wiederherstellen“ öffnet den Dialog wieder und füllt
  ihn samt der Materialzeilen aus, sobald der Bestand geladen ist.

- **Hangar.** Ein halb ausgefülltes neues Schiff bleibt im Tab erhalten, auch wenn du den Dialog
  schließt. Nach einem Neuladen bietet die Seite die Eingaben oben an; „Wiederherstellen“ öffnet den
  Dialog wieder und füllt ihn aus.

- **Operationen.** Eine halb ausgefüllte neue Operation bleibt im Tab erhalten. Nach einem Neuladen
  bietet die Seite die Eingaben oben an; „Wiederherstellen“ öffnet den Dialog wieder und füllt ihn
  aus.

- **Mein Inventar.** Ein halb ausgefüllter neuer Eintrag bleibt im Tab erhalten, samt gewähltem Ort.
  Nach einem Neuladen bietet die Seite die Eingaben oben an; „Wiederherstellen“ öffnet den Dialog
  wieder und füllt ihn aus.

- **Kartellbank.** Auch ein halb ausgefülltes neues Konto, eine Halter-Umbuchung und eine neue
  Berechtigung bleiben im Tab erhalten. Nach einem Neuladen bietet die Seite die Eingaben oben an;
  „Wiederherstellen“ öffnet den Dialog wieder und füllt ihn aus.

- **Neue Version.** Nach einem Update zeigt eine offene Seite „Das Basetool wurde aktualisiert“ mit
  dem Knopf „Neu laden“. Du speicherst wie gewohnt zu Ende und lädst die Seite neu, wenn du fertig
  bist; von selbst lädt sie nicht neu.

- **Mein Lager.** Die Materialansicht zeigt unter der Menge, was ein Material an den Terminals
  ungefähr einbringen würde, und schließt mit dem geschätzten Gesamtwert der angezeigten
  Materialien. Im Profil wählst du, ob dafür der Durchschnitts-, der Best- oder der Minimalpreis
  gilt (Standard: Durchschnitt); gestohlene Bestände und Materialien in Stück werden nicht bewertet.

### Changed

- **Benachrichtigungen zu Auftragsänderungen.** Eine neue Meldung „Auftrag vom Auftraggeber
  geändert" oder „von der zuständigen Einheit geändert" ersetzt deine ältere ungelesene Meldung
  derselben Art zum selben Auftrag; gelesene bleiben stehen. Viele Änderungen hintereinander füllen
  den Posteingang so nicht mehr.

- **Aufträge.** Eine verbundene Anwendung kann den Kommentar eines Auftrags ändern, ohne mit einer
  gleichzeitigen Änderung des Ansprechpartners im Basetool zusammenzustoßen. Ein veraltetes
  Bearbeitungsformular überschreibt weder Kommentar noch Ansprechpartner unbemerkt.

- **Freigabe per E-Mail.** Über die Freigabe oder Ablehnung einer Registrierung kommt eine E-Mail an
  die Adresse im Konto. Die Seite „Freigabe ausstehend" sagt das jetzt auch, statt auf eine fehlende
  Nachricht hinzuweisen.

- **Verbundene Anwendungen.** Die Datenschutzerklärung nennt, was eine Anwendung über Aufträge
  erhält und ändern darf, was das Basetool dazu speichert und dass Auftragsänderungen nicht
  zurückgenommen werden. Die Seite „Änderungen zurücknehmen" sagt, dass du einen stornierten Auftrag,
  Zielbetrag und Kommentar im Basetool zurücksetzt.

- **Profil.** Der Hinweis zu „Meinen Namen nicht an verbundene Anwendungen weitergeben" sagt, dass
  dein Name dann auch bei den Bearbeitern von Aufträgen fehlt.

- **Administration.** Das Zurücknehmen für alle Mitglieder weist darauf hin, dass Bankanträge und
  Aufträge nicht zurückgenommen werden und die Änderungen einer Anwendung im Audit-Log über den
  Client-Filter zu finden sind.

- **PDF-Exporte.** Kontoauszüge, 3-Monats-Report, Audit-Logs, Übergabeprotokolle und die
  Datenauskunft sind jetzt archivtaugliche PDF/A-4-Dateien (PDF 2.0). Der PDF-Betrachter zeigt
  den Dokumenttitel statt des Dateinamens, und alle Schriften sind eingebettet.

- **Ankauf-Bericht als CSV.** Die Datei trennt Felder jetzt nach RFC 4180 mit Komma statt
  Semikolon und beendet Zeilen mit CRLF. Beim Import in eine Tabellenkalkulation das Komma als
  Trennzeichen wählen.

- **Downloads.** Alle Dateidownloads melden sich dem Browser als normaler Anhang
  (`Content-Disposition: attachment`).

- **Barrierefreie PDFs.** Kontoauszüge, 3-Monats-Report, Audit-Logs, Übergabeprotokolle und die
  Datenauskunft sind jetzt getaggte PDF/UA-2-Dateien nach Well-Tagged PDF: Screenreader erkennen
  Überschriften, Tabellenköpfe und Zellen, und das Diagramm des Kontostandverlaufs hat eine
  Textbeschreibung. Das Aussehen bleibt gleich, die Dateien sind komprimiert und deutlich kleiner.

- **Kürzere Unterbrechung bei Updates.** Beim Neustart während eines Updates startet das Frontend
  jetzt vor dem Ingest-Gateway, das es nicht braucht. Die Wartungsseite verschwindet dadurch rund
  30 Sekunden früher, und sie lädt sich alle 10 statt alle 30 Sekunden neu.

- **Noch kürzere Unterbrechung bei Updates.** Ein Update startet die Anmeldung (Keycloak) nur noch
  neu, wenn sich ihre Erweiterung wirklich geändert hat. Bei den meisten Updates ist die
  Wartungsseite dadurch rund 30 Sekunden kürzer zu sehen.

- **Kürzere Unterbrechung bei Updates.** Frontend und Backend schließen beim Herunterfahren zuerst
  die offenen Live-Benachrichtigungs-Verbindungen und müssen nicht mehr jeweils 20 Sekunden auf sie
  warten. Die Wartungsseite ist dadurch bei jedem Update rund 40 Sekunden kürzer zu sehen; die
  Glocke verbindet sich danach von selbst neu.

- **Keine nächtliche Wartungsseite mehr.** Die tägliche Sicherung um 05:15 Uhr (Sommerzeit 06:15 Uhr)
  läuft jetzt bei laufendem Basetool. Die rund zwei Minuten Wartungsseite, in denen auch der
  Desktop-Extractor nichts hochladen konnte, entfallen.

- **Live-Aktualisierung.** Ein Bereich mit ungespeicherten Eingaben wird beim Wiederverbinden nach
  einem Update nicht mehr neu geladen, auch wenn du gerade woanders bist. Er wartet hinter dem
  Hinweis „Aktualisierungen verfügbar" und aktualisiert sich, sobald du speicherst oder verwirfst.

- **Ungespeicherte Eingaben wiederherstellen.** „Wiederherstellen“ ist jetzt ein umrandeter Knopf mit
  Symbol, damit „Speichern“ der einzige gefüllte Hauptknopf des Formulars bleibt. Das Angebot zu
  einem Dialog steht unter dem Seitenkopf, wo die Seite auch ihre anderen Hinweise zeigt.

- **Wartungsseite.** Die Seite, die während eines Updates erscheint, nutzt jetzt wie das Basetool die
  Schrift Lato. Der Edge liefert sie selbst aus, sodass sie auch lädt, solange die Anwendung neu
  startet.

### Fixed

- **Aufträge.** Ein neuer Material- oder Item-Auftrag erscheint auch im offenen Materialbedarf ohne
  Neuladen. Die Auftragsübersicht erfährt von jedem neuen Auftrag über den Server, egal über welchen
  Weg er angelegt wurde.

- **Datenschutzerklärung.** Lange Links wie die Adresse des Beschwerdeformulars brechen am Handy
  innerhalb der Karte um, statt sie seitlich scrollen zu lassen.

- **Live-Aktualisierung.** Ein Klick geht nicht mehr verloren, wenn ein Bereich genau während des
  Drückens neu geladen wird, etwa „Geld bewegen" kurz nach einer eigenen Buchung im Auftrag. Der
  Bereich aktualisiert sich jetzt erst, nachdem der Klick angekommen ist.

- **PDF-Zeiten.** Übergabeprotokolle, Kontoauszüge, der 3-Monats-Report und die Audit-Log-PDFs
  zeigen Uhrzeiten in deiner Zeitzone statt in UTC; die Website und das PDF nennen damit
  dieselbe Uhrzeit. Ein Übergabeprotokoll ohne bekannte Zeitzone kennzeichnet die Uhrzeit als
  „UTC" statt als „Lokalzeit".

- **Live-Aktualisierung.** Wer scrollt, während ein Bereich nach dem Speichern oder durch die
  Änderung eines anderen Mitglieds neu geladen wird, wird nicht mehr an die alte Stelle
  zurückgeworfen; ein Tipp oder Klick in diesem Moment geht nicht mehr ins Leere.

- **Speichern per Formular.** Bei Formularen, die ohne Neuladen speichern, ist der Speichern-Knopf
  jetzt auch dort während des Speicherns gesperrt, wo er es bisher nicht war, und nach dem Speichern
  gilt das Formular als gespeichert. Live-Aktualisierungen und wiederherstellbare Entwürfe warten
  dann nicht mehr auf Eingaben, die längst gespeichert sind.

### Security

- **Verbundene Anwendungen.** Eine Anwendung ändert das Org-Lager einer Einheit für dich nur noch,
  wenn du der Einheit direkt angehörst und ihr Logistiker bist, wie bei Mitgliederliste und
  Zuordnungszielen. Logistiker eines Bereichs oder der Organisationsleitung zu sein reicht für eine
  Einheit darunter nicht mehr, auch nicht zum Zurücknehmen solcher Änderungen.

- **Verbundene Anwendungen.** Für die Einträge im Org-Lager, das Schreiben dort, das Zurücknehmen
  solcher Änderungen und die Auftragsdetails im Bedarf zählt nur deine eigene Mitgliedschaft in der
  Einheit: ihr Logistiker-Haken oder ein Leitungsrang dort. Logistiker eines Bereichs oder der
  Organisationsleitung zu sein reicht für eine Einheit darunter nicht mehr, auch wenn du ihr als
  einfaches Mitglied angehörst.

## [v1.26.7](https://github.com/krt-profit/basetool/releases/tag/v1.26.7) - 2026-11-22

### Added

- **Bank – Anträge an unsere Konten.** Neben „Freigabe erteilen" gibt es jetzt „Ablehnen": Wer einen
  Antrag freigeben muss, kann ihn mit Begründung ablehnen. Der Antrag gilt dann als abgelehnt, und
  der Antragsteller erfährt den Grund.

### Changed

- **Impressum.** Neu gefasst nach § 5 DDG und § 18 Abs. 1 MStV: mit Land, zentraler Kontaktstelle
  nach dem Digital Services Act, Meldeweg für rechtswidrige Inhalte und Lizenzhinweisen; die
  veralteten Haftungs- und Streitbeilegungstexte entfallen. Auf Englisch heißt die Seite jetzt
  „Legal notice“.

- **Anmeldung.** Die Anmeldeseiten verlinken Impressum und Datenschutzerklärung.

- **Aufträge und Raffinerieaufträge.** „Material hinzufügen" und „Item hinzufügen" sind jetzt orange
  umrandet und stehen zusätzlich kompakt im Abschnittskopf, damit sie auch in langen Listen nicht
  untergehen. Nach dem Klick springt der Cursor direkt in die neue Zeile.

- **Hangar.** Der Herstellerfilter im Dialog „Schiff hinzufügen" zeigt nur noch Hersteller, die
  auch auswählbare Schiffe bauen. Waffen- und Komponentenhersteller ohne Schiff fallen weg; das gilt
  auch im Mitglieder-Hangar der Admins.

- **Materialbörse.** „Material suchen", „Item suchen", „Material anbieten" und „Item anbieten" wählen
  Material und Item jetzt über das Such-Dropdown wie bei Aufträgen, Lager und Raffinerie; die Liste
  erscheint nicht mehr als lose Aufzählung im Fenster. Material oder Item wählst du über einen
  Umschalter im Seitendesign statt über Radio-Buttons.

- **Schiffsauswahl.** Profitberechnung, Hangar, Einsätze und Einsatzvorlagen bieten nur noch Schiffe
  an, die in den Spieldaten stehen. Konzeptschiffe wie Hull D, Hull E oder Kraken und alte
  Doppeleinträge ohne Herstellerkürzel fallen weg.

- **Bestehende Schiffe.** Ein Hangar-Schiff oder eine Einsatz-Einheit mit einem solchen Typ bleibt
  erhalten, zeigt „Nicht im Spiel“ und lässt sich weiter bearbeiten, solange der Typ bleibt.

- **Hangar-Import.** Der Import legt keine Konzeptschiffe mehr neu an und listet sie unter „Nicht
  erkannt oder nicht im Spiel“; vorhandene Schiffe aktualisiert er weiter.

- **Datenschutzerklärung.** Neu gefasst nach dem heutigen Stand von Tool und Recht: alle Bereiche,
  Cookies, Protokolle und Fristen einzeln beschrieben, Versand über Lettermint, Rechte mit
  hervorgehobenem Widerspruchsrecht. Veraltete Musterpassagen (Einwilligungswiderruf, `XSRF-TOKEN`,
  Provider-Logdateien) entfallen.

### Fixed

- **Server.** Der Testserver nimmt auch nach einem Neustart keine ICMP-Redirects an. Der Schutz gilt
  jetzt für jede Netzwerkschnittstelle, auch für eine, die beim Start umbenannt wird.

- **Überwachung.** Der podman-Exporter liefert seine Image-Metriken wieder ohne Fehler. Zeigt ein
  neuer Image-Digest auf ein Image, das der Server schon hat, behält das Image nach dem Deploy und
  der wöchentlichen Bereinigung nur noch einen Namen statt zweier, die der Exporter doppelt meldete.

- **Überwachung.** Der podman-Exporter übernimmt neue und entfernte Images sofort statt erst bei
  seinem nächsten Neustart. Podman schreibt seine Ereignisse für den Dienstbenutzer dafür in eine
  Datei, die der Exporter lesen kann; das Journal des Systems war für ihn nicht lesbar.

- **Katalog.** Der UEX-Sync läuft wieder vollständig durch. Seit dem Zusammenführen der Constellation
  Mk IV Phoenix mit ihrer Emerald-Edition verwarf er die Phoenix bei jedem Lauf und brach danach
  ab, sodass Gegenstände, Preise und Raffinerie-Daten von UEX nicht mehr aktualisiert wurden.

- **Katalog.** Ein einzelnes Schiff, das der UEX-Sync nicht zuordnen kann, hält Gegenstände, Preise
  und Raffinerie-Daten von UEX nicht mehr auf; der Lauf meldet das Schiff weiterhin als
  unvollständig. Eine veraltete Spiel-UUID bei UEX blockiert ein Schiff nicht mehr, dessen Kennung der
  P4K-Import bestätigt. Eine zusammengeführte Edition übernimmt nie mehr das UEX-Listing oder den
  Wiki-Eintrag ihres Schiffs, und ihr Wiki-Eintrag legt keinen neuen Schiffstyp an.

- **P4K-Import.** Ein Schiff, dessen alter Spiel-Eintrag verschwunden ist, zieht beim Import wieder
  auf seinen Nachfolger um, auch wenn einzelne neue Lackierungen noch keinen Gegenstand haben oder
  seine Beschreibung von der neuen abweicht; die Beschreibung bleibt erhalten. Bisher blieb es dann
  als „Nicht mehr im Spiel“ stehen und fehlte in der Schiffsauswahl, etwa die Hammerhead und die
  Constellation Andromeda seit dem Import vom 18. November.

- **Externe Teilnehmer in abgerechneten Operationen.** Der Name eines externen Teilnehmers lässt
  sich auch nach der Auszahlung ändern oder entfernen, etwa auf einen Löschantrag hin. Der
  Auszahlungsvermerk bleibt erhalten.

- **Doppelte Schiffstypen.** Alte Einträge wie „Aurora CL“, „Skylark“ oder „Constellation Mk V
  Centaurus“ führt der nächste Spieldaten-Import mit dem echten Schiff („RSI Aurora Mk I CL“, „RSI
  Skylark“, …) zusammen. Hangar-Schiffe und Einsatz-Einheiten wandern dabei mit.

### Security

- **Datenschutz bei Protokollen.** Das Zugriffsprotokoll des Servers speichert Adressen und Referrer
  ohne Abfrageparameter, Suchbegriffe wie Namen aus der Personensuche landen dort nicht mehr. Die
  Anwendung schreibt keine IP-Adressen mehr in ihre Protokolle, und Traces enthalten auch in der
  vollständigen Adresse keine Kennungen mehr.

- **Aufbewahrung.** Alle Protokolldateien auf dem Server werden höchstens 31 Tage aufbewahrt: Die
  Fehlerprotokolle der Anwendung 30 statt 60 Tage, die Systemprotokolle mit ihrer Kopie des
  Zugriffsprotokolls 28 Tage statt bis zu fünf Wochen.

- **Datenschutz bei Protokollen.** Fehlerzeilen des Webservers gelangen ohne Suchbegriffe in den
  zentralen Protokollspeicher, und Protokolle des Anmeldedienstes ohne E-Mail-Adressen und
  Discord-Namen. Zähler der Anfragebegrenzung im Schnittstellen-Gateway verfallen nach einer Stunde.

- **Datensicherung.** Ereignisprotokoll und Anmeldesitzungen des Anmeldedienstes werden nicht mehr
  mitgesichert.

- **Kontolöschung.** Beim Löschen eines Kontos werden auch der eigene Kommentar zur
  Einsatzteilnahme und die Kontokennung in Auszahlungsvermerken und angelernten Import-Namen
  entfernt. Auszahlungsvermerke bleiben an der Teilnahme des gelöschten Kontos stehen.

- **Aufbewahrung von Namen.** Drei Jahre nach dem Vorgang werden Namen und Freitexte automatisch
  entfernt: Begründungen von Freigabeentscheidungen, Namen externer Teilnehmer und Gruppenleiter,
  Notizen und Spielernamen in Buchungsanträgen sowie Namen in Geldvorgängen und Übergaben
  abgeschlossener Aufträge. Die Einträge selbst bleiben. Neue Variablen
  `APP_PRIVACY_NAME_RETENTION_ENABLED`, `APP_PRIVACY_NAME_RETENTION_MAX_AGE` und
  `APP_PRIVACY_NAME_RETENTION_INTERVAL`.

## [v1.26.6](https://github.com/krt-profit/basetool/releases/tag/v1.26.6) - 2026-11-21

### Changed

- **Server.** skopeo, mit dem der Deploy-Lauf Images auflöst und sich an der Registry anmeldet, wird
  nicht mehr unbeaufsichtigt aktualisiert, sondern zusammen mit Podman in der geplanten Wartung,
  zuerst auf dem Testhost. So bleiben beide in einer Version, die zueinander passt.

- **Aufträge.** In der Übersicht ist klarer erkennbar, dass eine Zeile zum Auftrag führt: Beim
  Überfahren werden der Pfeil am Zeilenende orange und die Auftragsnummer unterstrichen. Auch ein
  Klick auf die aufgeklappte Materialliste oder den Pfeil öffnet jetzt den Auftrag.

- **Discord-Registrierungen.** Die Seite aktualisiert sich selbst, wenn eine offene oder abgelehnte
  Registrierung anderswo geändert wird, etwa Anzeigename oder Rang auf einem zweiten Tab. Freigeben,
  Ablehnen, Verknüpfen und Zusammenführen klappen danach ohne Neuladen; hat sich eine Registrierung
  doch inzwischen geändert, wird die Liste an Ort und Stelle aktualisiert.

### Fixed

- **Überwachung.** Ein Container, der noch nie gestartet ist, zählt bei `ContainerRestartLoop` und
  `ContainerStartTimeMissing` nicht mehr mit. Der podman-Exporter 2.0 meldet für ihn `-1` als
  Startzeit, was sonst einen Neustart doppelt zählen oder einen fehlenden Container verdecken würde.

- **Server.** Pakete aus EPEL kommen wieder aus dem Zweig für die Rocky-Version des Servers, nicht
  aus dem CentOS-Stream-Zweig, der ihr eine Version voraus ist. Der ungenutzte Mailserver `exim`,
  den fail2ban mitgebracht hatte, wird entfernt.

- **Filter auf dem Smartphone.** Der Filter-Button öffnet seine Filter wieder als Leiste über der
  unteren Navigation, über die volle Breite. Bisher klemmte das Feld als schmaler Streifen unter dem
  Button und verdeckte etwa auf der Auftragsseite den Umschalter „Meine / Zu bearbeiten / Alle".

- **Schiffskatalog.** Teilen sich ein Schiff und seine Schaufenster- oder Sondervariante im SC Wiki
  einen Namen, gehört der Schiffstyp jetzt immer dem Schiff selbst, egal in welcher Reihenfolge das
  Wiki beide liefert. Die Skylark bekommt dadurch wieder ihre UEX-Daten, und der tägliche UEX-Abgleich
  läuft wieder vollständig durch.

- **Aufträge.** Bei Item-Aufträgen zeigt die Übersicht unter „Gefordert“ das ganze
  benötigte Material aller bestellten Items. Herstellung und Übergabe verringern die Menge nicht
  mehr; der Fortschritt zählt Lagerbestand und das in hergestellten Items verbaute Material, ein
  komplett hergestellter Auftrag steht auf 100 % statt auf 0 %.

- **Listen.** Ein Klick oder Tipp auf eine beliebige Stelle einer Listenzeile öffnet sie jetzt auf
  jeder Breite – auch auf den Chevron, die Meta-Zeile am Handy und inaktive Sonderkommandos. Nur
  echte Bedienelemente fangen ihn selbst; ein geöffnetes „⋯"-Menü bleibt über den Zeilen darunter
  bedienbar.

- **Listen.** Beim Überfahren einer Zeile und bei Tastaturfokus wird der Chevron hausorange und
  der Titel orange unterstrichen.

- **Materialaufträge.** Eine Übergabe überschreibt die geforderte Menge nicht mehr. Jede Übergabe
  merkt sich, auf welche Materialzeile sie angerechnet wurde, und eine Überlieferung wird als
  Überschuss festgehalten. Die Auftragsseite zeigt pro Zeile „Gefordert“ und „Übergeben“.

- **Aufträge.** Bei Material-Aufträgen zeigt die Übersicht unter „Gefordert“ die bestellte Menge;
  der Fortschritt zählt Lagerbestand und bereits Übergebenes, ein komplett übergebener Auftrag
  steht auf 100 % statt auf 0 %.

- **Materialauftrag bearbeiten.** Das Formular zeigt die geforderte Gesamtmenge. Eine Zeile mit
  Übergaben kann nicht unter die übergebene Menge gesenkt, entfernt oder in eine andere
  Qualitätsstufe verschoben werden. Bei bestehenden Aufträgen wird die geforderte Menge aus Rest
  und Übergaben wiederhergestellt; eine frühere Überlieferung lässt sich dabei nicht mehr erkennen.

## [v1.26.5](https://github.com/krt-profit/basetool/releases/tag/v1.26.5) - 2026-11-20

### Security

- **Laufzeit, Java4Shell (CVE-2026-114938).** Backend, Frontend und Ingest laufen auf Temurin 27.0.1.1, Keycloak auf
  Red Hat OpenJDK 21.0.13.1; beide schließen die Lücke und die übrigen CVEs des OpenJDK-Advisorys vom 17.11. Der
  Übergangsschalter `-XX:-UseBASE64Intrinsics` entfällt damit.

## [v1.26.4](https://github.com/krt-profit/basetool/releases/tag/v1.26.4) - 2026-11-20

### Changed

- **Plattform.** Die drei Anwendungen laufen auf Spring Boot 4.2. Der Standard-Header `Forwarded` wird
  jetzt ignoriert; ausgewertet werden nur die `X-Forwarded-*`-Header des Proxys.

- **Plattform.** Die drei Anwendungen laufen auf Java 27 statt auf Java 25.

- **Bank-Anträge.** Eine Umbuchung nennt in der Antragsliste der Bankmitarbeiter das Zielkonto beim
  Namen statt bei der Nummer. Die Nummern beider Konten stehen klein darunter.

- **Verbundene Anwendungen.** Bei einer Umbuchung erhalten verbundene Anwendungen neben der Nummer
  des Zielkontos auch dessen Namen, in den eigenen Bankanträgen und in der Antragsliste der
  Bankmitarbeiter.

### Fixed

- **Updates.** Während eines Updates erscheint jetzt durchgehend die Wartungsseite statt einer
  leeren Antwort. Nur wenn der Proxy selbst neu startet, gibt es noch zwei bis drei Sekunden ohne
  Antwort.

- **Zertifikate und Proxy.** Ein erneuertes Zertifikat oder eine geänderte Proxy-Konfiguration wird
  jetzt ohne Unterbrechung geladen, statt den Proxy neu zu starten.

- **Bank-Anträge.** In der Antragsliste der Bankmitarbeiter steht hinter dem Antragsteller nicht
  mehr das Kürzel der Einheit, der das Konto gehört. Es sah aus wie die Einheit des Antragstellers.

### Security

- **Anmeldedienst.** Keycloak läuft auf dem neu gebauten Image 26.8.2-3 mit OpenJDK 21.0.13.1, das die
  Java-Lücke CVE-2026-114938 („Java4Shell“) schließt. Keycloak startet beim nächsten Deploy einmal neu.

## [v1.26.3](https://github.com/krt-profit/basetool/releases/tag/v1.26.3) - 2026-11-19

### Changed

- **Abhängigkeiten.** Neu gebaute PostgreSQL- und Redis-Images, postgres-exporter 0.21.1 und kleinere
  Updates der Build- und CI-Werkzeuge. Für Mitglieder ändert sich nichts.

### Security

- **Webserver.** Der vorgeschaltete nginx-Webserver läuft auf 1.31.9 und schließt damit zehn Lücken.
  Drei davon betreffen unsere Konfiguration: Sie erlaubten es, den Server über HTTP/2 oder TLS-Anfragen
  ohne Anmeldung lahmzulegen. Für Mitglieder ändert sich sonst nichts.

- **Seitenvorlagen.** Die Vorlagen-Engine Thymeleaf läuft auf 3.1.7 und schließt damit neun Lücken,
  darunter eine kritische und zwei hohe in der Absicherung von Vorlagenausdrücken. Werte, die eine
  Seite an ihre Skripte übergibt, werden strenger maskiert. Für Mitglieder ändert sich sonst nichts.

## [v1.26.2](https://github.com/krt-profit/basetool/releases/tag/v1.26.2) - 2026-11-19

### Fixed

- **Exchange-API, Materialien.** Eine verbundene Anwendung, die noch die ID eines zusammengeführten
  Materials schickt (etwa „Party Favors“), landet wieder bei dem Material, das bleibt („Fireworks“),
  statt die Buchung als unbekannt abzulehnen.

- **Lager und Exchange-API, Rohstoffe.** Ausgeblendete Materialien (etwa Boron, Xenon, Coal) lassen
  sich nicht mehr einbuchen, auch nicht über eine verbundene Anwendung. Vorhandene Bestände lassen
  sich weiter ausbuchen und umlagern.

- **Exchange-Sandbox, Testskripte.** `scripts/sandbox-smoke.py` und `scripts/sandbox-load.py`
  starten wieder, statt sofort mit `No module named 'dpop_reference'` abzubrechen.

## [v1.26.1](https://github.com/krt-profit/basetool/releases/tag/v1.26.1) - 2026-11-18

### Fixed

- **Überwachung.** Die IPv6-Prüfungen der Website, von Grafana und vom Ingest melden unter Podman 6
  keinen Ausfall mehr, obwohl die Seiten über IPv6 erreichbar sind. Sie erreichen den Server jetzt
  über seine eigene öffentliche IPv6-Adresse.

- Build: Python scripts with a shebang are committed executable and import-only modules carry none, so
  `ruffLint` passes on Linux CI again (REQ-OPS-060).

- **P4K-Import, Gegenstände und Hersteller.** Ein Import bricht nicht mehr mit einem doppelten
  `p4k_uuid` ab, wenn eine Zeile zu dem Datensatz umzieht, den ihre SC-Wiki-UUID oder ihr
  Klassenname nennt, und eine andere Zeile ihre bisherige GUID übernimmt. Kommt der Umzug nicht
  zustande, behält die Zeile ihre GUID.

- **Überwachung.** `LogStreamSilent` meldet eine ruhige Logdatei wie `fail2ban.log` nach einem
  Neustart von Alloy nicht mehr als „nicht getailt“. Die Regel prüft jetzt, ob Alloy die Datei
  liest, statt ob seit dem Neustart eine neue Zeile kam.

## [v1.26.0](https://github.com/krt-profit/basetool/releases/tag/v1.26.0) - 2026-11-18

### Added

- **Schiffsliste importieren.** Passt ein Name auf mehrere Schiffe, zeigt das Import-Ergebnis ihn
  unter „Nicht eindeutig" mit einer Auswahl; „Auswahl importieren" übernimmt die gewählten Schiffe,
  ohne Doppelte anzulegen.

### Changed

- **Frontend, Redis.** Live-Sync und Ingest-Handoff laufen über eine eigene Redis-Verbindung
  (`REDIS_SHARED_*`), die Sessions über die bisherige. Noch zeigen beide auf dieselbe Instanz;
  das bereitet den getrennten Session-Store vor (ADR-0388). Ist diese Redis beim Start nicht
  erreichbar, startet das Frontend trotzdem; Live-Sync verbindet sich nach.

- **P4K-Import, Schiffe.** NPC-, Missions- und Editionskopien eines Schiffs, das schon einen
  Schiffstyp hat, landen nicht mehr in der Prüfliste; der Bericht führt sie als „Durch Schiffstyp
  abgedeckt“. Schiffsfälle, die ein Import nicht mehr findet, schließt er selbst.

- **P4K-Import, Schiffe.** Ein Schiffstyp, der die GUID einer gleichnamigen Edition trägt, wechselt
  beim Import selbst auf die Basis (z. B. Carrack BIS2950 → Carrack). Verschwindet die GUID eines
  Schiffstyps aus dem Spiel, folgt er dem neuen Record mit seinem Namen (z. B. Hammerhead → GS)
  und bleibt für Hangar und Missionen erhalten.

- **P4K-Import, Schiffe.** Früher angelegte NPC-Schiffstypen, auf die nichts verweist (etwa
  „Drake Clipper“ einer KI-Crew), versteckt der Import selbst und gibt ihren Namen für das echte
  Schiff frei; sie landen nicht mehr in der Prüfliste.

- **P4K-Import, Schiffe.** Hat das Wiki einen Schiffstyp ein zweites Mal angelegt (etwa „Idris-M“
  neben „Aegis Idris-M“), führt der Import beide zusammen: Hangar-Schiffe, Missionseinheiten und
  Vorlagen zeigen danach auf den verbleibenden Schiffstyp, alte Verweise funktionieren weiter.

- **P4K-Import, Schiffe.** Der Import erkennt weitere doppelte Schiffstypen und führt sie
  zusammen: Wiki-Einträge einer Sonderedition (etwa „Eclipse“ neben „Aegis Eclipse“), Einträge mit
  dem Spielnamen eines Schiffstyps und alte Schiffstypen, deren Spielobjekt durch ein neues ersetzt
  wurde (etwa die Constellation Aquila).

- **P4K-Import, Schiffe.** Schiffstypen, die nur UEX angelegt hat und deren voller UEX-Name der
  Spielname eines Schiffstyps ist (etwa „Prowler“ neben „Esperia Prowler“), führt der Import mit
  diesem zusammen.

- **P4K-Import, Schiffe.** Führt das Spiel ein Schiff unter einem alten und einem überarbeiteten
  `_GS`-Datensatz mit gleichem Namen (etwa die Constellation Mk IV Phoenix und Taurus), führt der
  Import die beiden Schiffstypen zum überarbeiteten zusammen. Verschwundene Sondereditionen (etwa
  Phoenix Emerald, Hammerhead 2949 Best In Show) gehen in ihrem Grundschiff auf, und UEX legt sie
  danach nicht neu an.

- **P4K-Import, Gegenstände.** Prüffälle zu Gegenständen schließen sich, sobald ein Import sie nicht mehr findet. Ein
  gespeicherter Gegenstand, der zu einem anderen Spieleintrag gehört, gilt nicht mehr als Namenstreffer, seine Kopien
  zählen als abgedeckt, und namenlose oder nicht erhältliche Gegenstände öffnen keinen Fall mehr.

- **Server.** Die Einstellung, über die die Dienste den eigenen Server erreichen, liegt jetzt in einer
  eigenen Zusatzdatei. So bleibt sie nach dem Update auf Rocky Linux 10.3 mit Podman 6 wirksam, ohne
  die Grundeinstellungen der Distribution außer Kraft zu setzen.

- **P4K-Import, Gegenstände.** Früher angelegte Welt- und NPC-Objekte (Konsolen, Türen, Bildschirme, Haarfarben …), die
  kein Mitglied verwendet, verschwinden aus den Auswahllisten, statt als Prüffall zu warten; verwendete bleiben ein Fall.

- **Abgleichbericht, Hersteller.** UEX und SC Wiki melden keine Kürzel-Abweichung zu den Spieldateien mehr, denn
  UEX-Spitzname und Wiki-Code sind keine Spielcodes; rund 117 Meldungen am Tag entfallen, Namensabweichungen bleiben.

- **UEX-Sync, Gegenstände.** Listet UEX einen Gegenstand doppelt, führt der Abgleich den zweiten
  Eintrag mit dem Gegenstand aus dem Spiel zusammen, samt Verweisen und Preisen; Mitglieder sehen
  ihn nur noch einmal.

- **Erhältlich bei.** Der P4K-Import ordnet deutlich mehr Shops ihrem UEX-Terminal zu, auch bei
  abweichender Schreibweise, Spitznamen oder Shops in einem Stadtviertel; die Artikelseite nennt
  dadurch für viel mehr Shops den Terminalnamen.

- **P4K-Prüfliste.** Orte und Shops, die es im Spiel nicht gibt oder deren Verknüpfung nichts
  anzeigen würde, erzeugen keinen Prüffall mehr; offene Fälle dieser Art schließt der nächste
  Import.

- **P4K-Import, Rohstoffe.** Rohstoffe finden ihren SC-Wiki-Eintrag über ihren Ressourcentyp, die drei SLAM-Verpackungen
  zählen als ein Rohstoff, und Rohstoffe ohne Kategorie bekommen die ihres Ressourcentyps; die meisten Rohstoff-Prüffälle
  und Identitätsmeldungen entfallen.

- **Rohstoffe.** Rohstoffe, die es im Spiel nicht gibt, öffnen keinen Kategorie-Prüffall mehr. UEX-Rohstoffe ohne
  Spielquelle, Preis und Verwendung (etwa Boron, Xenon, Coal) verschwinden aus Listen und Auswahlfeldern, bis eine Quelle
  oder ein Preis sie zurückbringt.

- **Rohstoffkategorien.** Zwei gleichnamige Kategorien unterscheidet ein Zusatz, etwa „Hergestellte Produkte (Bulk
  Supplies)“.

- **Rohstoffe.** Doppelte Rohstoff-Einträge, die niemand verwendet, räumt der P4K-Import selbst auf: etwa „Audio-Visual
  Equipment“, „Lastaprene“ und „Raw Ouratite“ gehen in ihrem Gegenstück auf, „Construction Salvage“ und „Construction
  Rubble“ übergeben ihre Wiki-Daten an die gleichnamigen UEX-Rohstoffe. Die zugehörigen Prüffälle schließen sich.

- **Blaupausen.** Benennt das Spiel eine Blaupause um, bleiben deine Einträge unter dem alten Namen ihr zugeordnet, etwa
  bei den Neutrino-Racing-Helmen und -Anzügen.

### Fixed

- Navigation: „Tastenkürzel“ und „Anpassen“ im Benutzermenü der Leiste kleben nicht mehr aneinander, sondern stehen mit Abstand in einem eigenen Abschnitt.

- **Große Änderung bestätigen.** Die Bestätigungsseite für zurückgehaltene Massenänderungen einer
  verbundenen Anwendung lädt jetzt auch große Änderungen, etwa einen Umzug des ganzen Lagers, statt
  bei „Wird geladen …“ stehen zu bleiben. Scheitert das Laden doch einmal, zeigt sie eine Meldung
  mit „Erneut versuchen“.

- **Bedarf & Spenden.** Lange Material- und Itemnamen brechen in der Bedarfsliste auf Tablets um.
  Die Zeilenaktionen bleiben sichtbar, und die Seite scrollt nicht mehr seitlich.

- **Schiffskatalog.** Die Schiffsbeschreibung bleibt leer, wenn keine englische Fassung vorliegt.

- **Bedarf & Spenden.** Die Bedarfsliste passt auf Tablets auch mit langen Namen und Hinweisen
  in den Inhaltsbereich. Auf dem Dashboard bleiben lange Material- und Itemnamen in ihrer Kachel lesbar.

- **Ankaufbericht.** „Kopieren" im Forumtext-Dialog legt den Text wieder in die Zwischenablage,
  statt in Chrome, Edge und anderen Chromium-Browsern nur einen Fehler zu melden.

- **Updates.** Ein Update, das einen Dienst umbenennt oder entfernt, nimmt die Anwendung erst im
  eigentlichen Neustart vom Netz statt schon während des Herunterladens. Scheitert es vorher, läuft
  die bisherige Version ungestört weiter, und ein zurückgerolltes Update startet wieder alle Dienste
  der bisherigen Version.

- **Updates.** Fehlt auf dem Server ein Verzeichnis oder eine Datei, die ein neuer Dienst braucht,
  lehnt die Auslieferung das Update ab, bevor sie etwas ändert.

- **Schiffstypen-Abgleich.** UEX- und SC-Wiki-Abgleich finden einen Schiffstyp auch unter dem
  Spielnamen, den der P4K-Import vergibt (z. B. „Anvil Carrack“ statt „Carrack“). Nach einem
  P4K-Import entsteht dadurch kein zweiter Schiffstyp mit dem Kurznamen mehr.

- **Auftrag anlegen.** Auf dem Handy ragt die Materialzeile in Safari auch beim erneuten Öffnen des
  Formulars nicht mehr über den rechten Bildschirmrand hinaus.

- **UEX-Sync, Schiffe.** Listet UEX ein Schiff doppelt (etwa „Retaliator“ und „Retaliator Bomber“
  oder zweimal „Sabre Raven EX“), hängt nur noch eine Listung am Schiffstyp; die andere legt keinen
  zweiten Schiffstyp mehr an und blockiert den Abgleich nicht mehr.

- **Navigation anpassen.** Wer kurz hintereinander verschiebt und zurücksetzt oder einen Favoriten
  verschiebt und gleich entfernt, sieht keinen falschen Hinweis „In einem anderen Fenster geändert“
  mehr; beide Änderungen werden gespeichert.

- **Schiffsliste importieren.** Exporte wie CCU Game Fleetview erkennen wieder Schiffe, deren
  Katalogname mit dem Hersteller beginnt („Talon" findet „Esperia Talon"). Steht ein Schiff zweimal
  im Katalog, mit und ohne Hersteller, zählt es als ein Schiff und landet bei dem Eintrag, den dein
  Hangar schon nutzt.

- **SC-Wiki-Abgleich, Schiffe.** Teilen sich mehrere Wiki-Fahrzeuge einen Namen und ist eines die Basis der anderen
  (etwa die Galaxy und ihre Module), verknüpft die Basis den Schiffstyp. Die Galaxy bekommt ihre Wiki-Daten, und der
  tägliche Wiki-Abgleich bleibt nicht mehr hängen.

- **P4K-Import, Gegenstände.** Ein Gegenstand, der die GUID einer gleichnamigen Kopie oder eine nicht mehr geführte GUID
  trägt, wechselt zu dem Eintrag, den seine Wiki-UUID oder sein Klassenname nennt; sein GUID-Konflikt schließt sich.

- **Gegenstände.** Auswahllisten bieten keine Gegenstände mehr an, die keine Quelle mehr führt (kein P4K-Treffer, im SC
  Wiki gelöscht, kein aktiver UEX-Eintrag), meist alte Schiffseinträge, die das Wiki früher als Gegenstände lieferte.
  Bestehende Einträge zeigen sie weiter.

- **P4K-Import, Hersteller.** Hersteller, die die Spieldateien doppelt führen (etwa RSI und RSI_2025), zählen als eine
  Marke; rund 2.250 Gegenstände und 300 Schiffe bekommen so wieder ihren Hersteller. Einträge, die nur den Namen einer
  anderen Marke tragen, überschreiben ihn nicht mehr, und Hersteller-Prüffälle schließen sich selbst.

- **P4K-Import, Schiffe.** Nennt der Schiffsname eine andere Marke als die Spieldateien, gilt der Name: Die Esperia
  Stinger ist wieder Esperia, die Vanduul Scythe wieder Vanduul.

- **Katalog, Hersteller.** Hersteller, die UEX anders schreibt als die Spieldateien (etwa „Vanduul
  Clans“ neben „Vanduul“ oder „Musashi Industrial and Starflight Concern“ neben MISC), gibt es nicht
  mehr doppelt: Der UEX-Abgleich führt sie mit dem Hersteller aus den Spieldateien zusammen, Items
  und Schiffstypen hängen danach an diesem.

- **Katalog, Materialien.** Waren, die UEX doppelt führt, gibt es nicht mehr zweimal: „Party
  Favors“ geht beim nächsten UEX-Abgleich in „Fireworks“ auf, dem Material aus den Spieldateien.
  Lagerbestände, Aufträge, Bedarfe, Einkäufe, Börsen-Gesuche, Raffinerieaufträge und Terminalpreise
  hängen danach an „Fireworks“.

- **Aufträge.** Findet der Item-Auftragseditor keine bearbeitende Einheit, sagt der Hinweis jetzt,
  dass in der Profit-Hierarchie gerade keine aktive Einheit zur Auswahl steht, statt auf eine
  Freischaltung in den Einstellungen zu verweisen, die es nicht mehr gibt.

- **Server.** Der Deploy-Lauf meldet sich für sein eigenes Registry-Login über skopeo statt über
  Podman an. So bleibt keine Podman-Sperrdatei zurück, deren Löschung SELinux bei jedem Lauf
  verweigert und protokolliert.

- **Testsystem: Einweisungsdaten.** `scripts/seed-briefing.py` läuft wieder durch: Ein einziger
  Profit-Bereich trägt alle Test-Staffeln und das Spezialkommando, die Aufträge legt der Logistiker
  an, und der Seed-Client bekommt den `kc-admin-api`-Scope, den Keycloak 26.8.2 für das Admin-API
  verlangt. Nach dem Leeren der Datenbank braucht der Seed vorher den P4K-Import.

### Security

- **Exchange-Gateway.** Das Gateway schickt Redis keine Lua-Skripte mehr: Byte-Budget,
  Schreibkontingente und Idempotenz-Sperren laufen als optimistische Transaktionen. Jeder
  Redis-Befehl läuft höchstens einmal, mit 2 s Zeitlimit; Abbrüche zählt eine neue Metrik mit Alarm.
  Vor dem Release wird die Redis-ACL neu gerendert und geladen (ADR-0389).

- **Redis-Monitoring.** Der Monitoring-Nutzer darf nur noch die Befehle des Exporters, kein
  `CLIENT TRACKING` mehr, über das sich Session-IDs mitlesen ließen; kein Dienst-Nutzer darf es.

- **Redis getrennt.** Die Sessions liegen in einer eigenen Redis-Instanz (`redis-session`), die nur
  das Frontend erreicht; Exchange, Ingest-Übergaben und Live-Sync laufen über `redis-shared`. Der
  Umzug braucht drei neue Passwörter (`REDIS_SESSION_*`) und zwei gerenderte ACL-Dateien unter
  `/etc/basetool/redis/`; niemand wird abgemeldet (ADR-0388).

- **Redis-ACL gehärtet.** `render-redis-acl.py` verweigert ein ungesetztes `REDIS_DEFAULT_USER`, ein
  Passwort unter zwei Variablen und Rechte außerhalb der eigenen Instanz; `check-conformance.py`
  prüft neu, dass `default` aus ist und nur Frontend und Exporter am Session-Netz hängen. Der
  Registry-Abgleich schreibt die Sperrlisten vor der Registry.

- **Laufzeit, Java4Shell (CVE-2026-114938).** Backend, Frontend, Ingest und Keycloak starten mit abgeschaltetem
  hardwarebeschleunigtem Base64-Decoder (`-XX:-UseBASE64Intrinsics`). Das schließt die Pre-Auth-Lücke auf
  AVX-512-Hosts, bis gepatchte JDK-Images erscheinen.

## [v1.25.0](https://github.com/krt-profit/basetool/releases/tag/v1.25.0) - 2026-11-15

### Added

- **Patchwechsel.** Admins erfassen einen Star-Citizen-Patch einmal für alle Einheiten: Bezeichnung, Live-Zeit, Patch-Art und Optionen, mit Live-Vorschau, Bestätigung per Eingabe der Bezeichnung und Historie. Laufende Raffinerieaufträge, die vor der Live-Zeit gestartet wurden, werden dabei storniert; Auditbereich „Patchwechsel“ (REQ-PATCH-001…009).

- **Lager.** Solange der Umzug eines Mitglieds aussteht, wird sein Bestand von vor dem Live-Gang nicht mit neuen Buchungen zusammengeführt; danach wieder wie gewohnt (REQ-PATCH-004).

- **Exchange.** Änderungen eines Patchwechsels tragen die Quelle `patch` mit Id und Bezeichnung; stornierte Raffinerieaufträge zeigen `canceledByPatch` (REQ-PATCH-007).

- **Hangar: Herkunft eines Schiffs.** Jedes Schiff ist jetzt „Gepledged", „Ingame gekauft" oder „Herkunft unbekannt"; ein späterer Patch-Wipe entfernt nur ingame gekaufte Schiffe. Beim Hinzufügen ist die Wahl Pflicht, im Bearbeiten-Dialog und über die Auswahlleiste („Als gepledged markieren" / „Als ingame gekauft markieren") änderbar, auch für Admins im Mitglieder-Hangar. Importierte Schiffe und Schiffe mit Pledge-ID sind fest als gepledged; ein Hinweis zählt Schiffe mit unbekannter Herkunft, ein Schalter filtert sie.

- **Exchange: `origin` am Schiff.** Verbundene Anwendungen lesen und schreiben die Herkunft eigener Schiffe (`PLEDGE`, `IN_GAME`, `UNKNOWN`); ein importiertes Schiff liest immer `PLEDGE` und lehnt anderes mit `ORIGIN_LOCKED` ab. Pledge-ID, Datum und Preis bleiben weiterhin privat.

- **Patchwechsel: Währungs-Wipe.** Die Option setzt die Kartellbank auf ihre Salden zur Live-Zeit zurück, spätere Buchungen bleiben; offene Bankanträge und Bankvorgänge von Aufträgen von davor werden storniert, und ein stornierter Bankantrag nennt unter seinem Status den Patchwechsel als Grund. aUEC-Bestände, die es zur Live-Zeit gab, werden als Fehlbetrag mit der Patch-Bezeichnung ausgebucht, Zusagen von davor enden; Vorschau und Auditereignisse inklusive (REQ-PATCH-040…046, ADR-0384).

- **Patchwechsel: Wipe.** Ein Patchwechsel löscht jetzt, was der Patch im Spiel gelöscht hat: Lagerposten aller Mitglieder (eigene, Pool und persönliche) nach Wipe-Gruppen über Katalogtypen, dazu Ausnahmen für einzelne Items oder Materialien zum Behalten oder zusätzlichen Löschen, und Ingame gekaufte Schiffe. Betroffen ist nur, was vor der Live-Zeit angelegt wurde; die Vorschau zählt jede Gruppe und jede Ausnahme (REQ-PATCH-010…018).

- **Abhängiges.** Materialbörsen-Angebote auf gelöschtem Bestand enden mit der gewohnten Nachricht, Spendenzusagen werden zurückgezogen und nennen in „Meine Spenden“ und „Eingehende Spenden“ den Patchwechsel als Grund, Vormerkungen für Aufträge entfallen; Aufträge mit ungültiger Zuständigkeit blockieren den Wipe nicht (ADR-0382).

- **Patchwechsel: neue Home Location.** Fragt ein Patchwechsel nach der Home Location, wählt jedes Mitglied, dessen Konto vor dem Live-Gang bestand, beim nächsten Aufruf seine neue Home Location; danach ziehen seine Lagerposten (eigene und für Einheiten gehaltene) und Schiffe von vor dem Live-Gang einmalig dorthin um, Zweckbindungen, Spenden und Angebote bleiben erhalten.

- **Nach der Wahl.** Die Seite zeigt, wohin und was umgezogen ist, und führt mit „Weiter zum Basetool“ zurück; sie springt nicht von selbst weg. Fragt ein neuer Patchwechsel, leitet schon die erste abgelehnte Anfrage auf die Abfrage.

- **Umzugssperre.** Bis zur Wahl sind diese Posten und Schiffe für andere gesperrt: Lager und Hangar zeigen sie als „Umzug ausstehend“ mit gesperrten Aktionen, verbundene Anwendungen erhalten `409 RELOCATION_PENDING`, neue Buchungen bleiben möglich.

- **Admin.** Admins wählen im neuen Mitglieder-Reiter „Home Location“ für ein Mitglied, beenden eine laufende Abfrage in der Patchwechsel-Historie vorzeitig, und die Kennzahl `basetool_patch_change_relocations_pending` zeigt, wer noch umziehen muss.

- **Profil: Meine Home Location.** Im Profil wählst du deine Home Location aus den gepflegten Home Locations; sie füllt den Lagerort beim Einbuchen, beim Einlagern aus der Raffinerie und beim Anlegen eines Schiffs vor und verschiebt nichts. Deine Wahl bei einem Patchwechsel überschreibt sie, jede Änderung steht im Audit-Log „Patchwechsel“.

- **Patchwechsel für verbundene Anwendungen.** Mit der Fähigkeit `exchange.patch.read` liest eine verbundene Anwendung wie VerseKit den letzten Patchwechsel mit seinen Optionen, der Wipe-Liste samt Katalogtypen und Ausnahmen sowie deine Home-Location-Abfrage mit Vorschau; mit `exchange.patch.write` wählt sie deine neue Home Location nach denselben Regeln wie im Basetool und löst den Umzug aus.

- **Gegen den Patchwechsel geschrieben.** Schreibt eine Anwendung auf einen Lagerposten oder ein Schiff, das ein Patchwechsel verschoben oder gelöscht hat, erhält sie `REMOVED_ELSEWHERE` mit der Kennung des Patchwechsels und übernimmt das Ergebnis, statt nachzufragen. Ist der Posten nur zum Teil umgezogen oder das Schiff verschoben, nennt auch der `VERSION_CONFLICT` den Patchwechsel.

- **Missionsvorlagen.** Eine Vorlage kann jetzt auch Beschreibung, TS-Zeit, geplanten Start und
  geplantes Ende (als Uhrzeiten), Treffpunkt, Sichtbarkeit und Frequenzen vorgeben. Jeder
  Bestandteil ist optional: Im Editor fügst du nur hinzu, was die Vorlage vorgeben soll.

- **Einsatz anlegen.** Beim Wählen einer Vorlage entscheidest du in einem Dialog, welche Teile du
  übernimmst; Teile, die Eingaben ersetzen würden, sind markiert. Frequenzen lassen sich jetzt
  direkt beim Anlegen eintragen (Migration `V431`).

### Changed

- Auftragsdetail: Das Umschreiben der verantwortlichen Einheit ist aus dem Kopfbereich in einen eigenen Dialog „Verantwortung umschreiben“ im „…“-Menü gewandert.

- Auftragsdetail: Die Staffelunterstützung ist ein einklappbares Panel, das in der Kopfzeile die aktiven Staffeln zeigt und sich den Auf/Zu-Zustand im Browser merkt.

- **Gemeinsames Lager gegen den Patchwechsel geschrieben.** Schreibt eine verbundene Anwendung auf einen Eintrag im gemeinsamen Lager einer Einheit, den ein Patchwechsel gelöscht hat, erhält sie `REMOVED_ELSEWHERE` mit der Kennung des Patchwechsels statt `NOT_PERMITTED`. Hat der Umzug den Eintrag verschoben, nennt der `VERSION_CONFLICT` den Patchwechsel ebenfalls. Maßgeblich ist die letzte Änderung genau dieses Eintrags.

- **Abhängigkeiten.** Flyway 13.12.2, zstd-jni 1.5.7-28 und Loki 3.7.10 sowie aktuelle Build- und
  Prüfwerkzeuge (Node.js 26.13.1, Trivy 0.76.2, CycloneDX 3.6.1, Playwright 1.65). Keine Änderung
  an Oberfläche oder Konfiguration.

### Fixed

- **Exchange-Sandbox: Bank-Fähigkeiten.** Der Testclient der Sandbox hat jetzt auch `exchange.bank.read`, `exchange.bank.request` und `exchange.bank.queue`, wie die Sandbox-Seite verspricht, und der Seed schaltet die Kartellbank für verbundene Anwendungen ein.

- **Zustimmung und Home Location.** Trifft ein Seitenabschnitt auf die noch fehlende Zustimmung zu den Nutzungsbedingungen oder die noch offene Wahl der Home Location, führt die Seite sofort zur Zustimmung bzw. zur Abfrage, statt den Abschnitt leer anzuzeigen.

- „⋯“-Menüs ragen auf dem Smartphone nicht mehr über den Bildschirmrand, wenn ihr Knopf mitten in der Zeile sitzt – etwa „Verantwortung umschreiben“ im Auftragsdetail.

- **Dashboard.** Kann ein Widget nicht geladen werden, sitzt der Knopf „Erneut versuchen“ nicht mehr
  am Rand der Box, sondern mit demselben Abstand wie der Hinweistext darüber.

- **Zustimmung und Home Location.** Auch Speichern per AJAX, Formular-Rückfälle und parallel geladene Seitenteile führen beim ersten abgewiesenen Aufruf sofort zur Zustimmung bzw. zur Abfrage der Home Location, und eine neue Live-Sync-Verbindung prüft beide Schritte frisch, statt einer bis zu einer Minute alten Freigabe zu vertrauen.

- **Profil: Meine Home Location.** Kann die gespeicherte Home Location nicht gelesen werden, zeigt der Abschnitt das an und bietet kein Formular, statt „keine Wahl“ anzuzeigen und beim Speichern einen Konflikt zu melden.

- **Einkauf und Bank.** Wird ein Deal storniert, während die Bank über einen seiner Anträge entscheidet, blockieren sich die beiden nicht mehr gegenseitig; sie laufen nacheinander durch.

- **Bank-Reset.** Eine gebührenfreie Umbuchung zwischen Verwahrern, die gleichzeitig mit dem Wipe-Reset gebucht wird, wartet auf ihn, sodass der Reset die Bestände genau auf null setzt.

- **Home-Location-Abfrage ohne gepflegte Home Location.** Ein Patchwechsel mit Home-Location-Abfrage lässt sich nur auslösen, wenn mindestens eine Home Location gepflegt ist. Verschwindet die letzte während einer laufenden Abfrage, erreicht ein Admin trotz Abfrage die Patchwechsel-Seite zum Beenden und die Pflege der Locations (REQ-PATCH-063).

- **Wahl gehört zur angezeigten Abfrage.** Die Wahl der Home Location nennt die Abfrage, die die Seite zeigte; hat inzwischen ein neuer Patchwechsel neu gefragt, wird sie mit `409 HOME_LOCATION_PHASE_CHANGED` abgelehnt und die Abfrage neu geladen, im Basetool wie bei verbundenen Anwendungen (Pflichtfeld `patchChange`, REQ-PATCH-062).

- **Umzugssperre für Zweckbindungen.** Andere Mitglieder können die Auftrags- und Missions-Zweckbindungen eines gesperrten Lagerpostens nicht mehr ändern oder entfernen (REQ-PATCH-023).

- **Sperre und Patchwechsel ohne Lücke.** Schreibvorgänge, die die Umzugssperre prüfen, lesen die Abfrage frisch und können nicht mehr mit einem gleichzeitigen Patchwechsel überkreuzen; während ein Patchwechsel eingetragen wird, lehnen sie mit 409 ab (REQ-PATCH-064).

- **SC-Wiki-Abgleich.** Ein Schiffstyp, dessen Spiel-UUID das Wiki nicht mehr führt, folgt dem
  Wiki-Fahrzeug mit seiner P4K-GUID. Ein Name, den ein verschwundenes Fahrzeug einer anderen Klasse
  belegt, wird nur noch gemeldet und lässt den nächtlichen Abgleich nicht mehr fehlschlagen.

- **Lager-Zuordnungen lassen das Material unberührt.** Eine Zuordnung eines Lagerpostens zu einem Auftrag oder Einsatz und das Setzen von „Geliefert“ erhöhen nur noch die Version des Postens, nicht mehr die seines Materials. Eine gleichzeitige Material-Bearbeitung bekommt daher keinen falschen Versionskonflikt mehr, und ein Material ohne Version lässt diese Schreibvorgänge nicht mehr scheitern (REQ-INV-027).

- **Währungs-Wipe nach einem Wipe-Reset.** Wurde die Kartellbank zwischen der Live-Zeit eines Patchwechsels und seiner Erfassung schon per Wipe-Reset auf null gesetzt, bucht der Währungs-Wipe nichts mehr aus: Ein- und Auszahlungen nach diesem Reset bleiben auf Konten und Haltern stehen, und kein Konto zählt als bei null gestoppt (REQ-PATCH-041, ADR-0384).

- **Exchange: lange Katalognamen brechen keine Antwort mehr.** `catalog/locations` und `catalog/resolve` kürzen den Namen eines Lagerorts, Gegenstands, Materials oder Schiffstyps auf die 200 Zeichen, die das v1-Schema erlaubt, wie es die Feeds schon tun. Ein längerer Name ließ bisher die ganze Antwort mit `502` scheitern (REQ-XCH-026).

- **Exchange: ein gekürzter Name findet seinen Lagerort wieder.** Schickt eine verbundene Anwendung den auf 200 Zeichen gekürzten Namen eines Lagerorts oder einer Raffineriemethode zurück, landet die Buchung beim richtigen Eintrag, sofern kein Eintrag genau so heißt und nur einer auf diesen Namen gekürzt wird (REQ-XCH-026).

- **Zustimmung und Home Location.** Auch die übrigen Speicher- und Ladeaktionen der Seiten (Missionen, Lager, Aufträge, Raffinerie, Hangar, Profil, Mitglieder- und Admin-Seiten) führen beim ersten abgewiesenen Aufruf sofort zur Zustimmung zu den Nutzungsbedingungen bzw. zur Abfrage der Home Location, statt eine Fehlermeldung oder einen leeren Bereich zu zeigen.

- **Rechtliche Seiten bleiben lesbar.** Impressum, Datenschutz, Nutzungsbedingungen und Open-Source-Lizenzen öffnen sich auch, solange die Zustimmung oder die Wahl der Home Location aussteht, und leiten nicht mehr zur Abfrage weiter; Seitenleiste und Navigation zeigen dort nur ihre Grundansicht.

- **Konten-Zusammenführung ohne Deadlock.** Die Admin-Zusammenführung zweier Konten nimmt die Sperre der Auftrags-Geldkonten jetzt vor den beiden Kontozeilen, in derselben Reihenfolge wie jede Geldbuchung und ihre Benachrichtigung. Läuft gerade eine Geldbenachrichtigung für eines der Konten, scheitert die Zusammenführung nicht mehr an einem Datenbank-Deadlock (REQ-SEC-046).

- **aUEC-Aufträge: Bankkonto bleibt vorbelegt.** Aktualisiert sich der Geldbereich eines Auftrags live, während der Dialog „aUEC bereitstellen“ gerade die Bankkonten lädt, ist das Konto der verantwortlichen Einheit trotzdem vorgewählt statt „Bitte wählen“ (REQ-ORDERS-067).

- **Einsatz auf dem Handy.** Eine lange Faktenleiste (z. B. mit Endzeit und Treffpunkt) machte die
  ganze Einsatzseite breiter als das Display; jetzt scrollt nur die Leiste seitlich.

### Security

- **Monitoring.** Grafana meldet nur noch über Keycloak an: das Formular mit Nutzername und Passwort
  ist abgeschaltet, `/login` leitet direkt zu Keycloak weiter.

- **Sicherheitsupdates für Datenbank, Login und Monitoring.** PostgreSQL 18.7 (rund 50 behobene
  CVEs), Grafana 13.3.1 (sechs CVEs) und ein neu gebautes Keycloak-26.8.2-Image. Für Mitglieder
  ändert sich nichts; wirkt nach dem nächsten Deploy.

## [v1.24.2](https://github.com/krt-profit/basetool/releases/tag/v1.24.2) - 2026-11-14

### Fixed

- **Lager.** Der Hinweis in der Übersicht erklärt, welche Lagerbestände zusammengefasst werden.

- **Materialien.** Die Handelsliste zeigt nur noch Materialien mit mindestens einem positiven Einkaufs- oder Verkaufspreis.

- **Lange Texte.** Missionsbeschreibungen und die Bemerkungen in Materialbörse und Materialgesuch
  lassen sich wieder mit bis zu 20.000 Zeichen speichern, statt ab 8.000 Zeichen mit einem Fehler
  abgelehnt zu werden.

- **Verbundene Apps.** Große, zur Bestätigung zurückgehaltene Änderungspakete lassen sich wieder
  in der Vorschau ansehen und bestätigen.

- **Missionsvorlagen.** Wer mehreren Einheiten angehört und beim Anlegen einer Mission noch keine
  Einheit gewählt hat, bekommt bei der Vorlagenauswahl keine Fehlermeldung mehr, sondern eine leere
  Liste bis zur Wahl der Einheit.

- **Navigation.** Eine Adresse, die denselben Parameter mehrfach enthält, öffnet die Seite wieder,
  statt auf einer Fehlerseite zu landen.

- **Erster Discord-Login.** Die Prüfung, die beim ersten Discord-Login eines bestehenden Mitglieds
  ein zweites Konto verhindert, greift wieder; ohne eingebundenes Zertifikat hatte sie jede
  Anmeldung ungeprüft passieren lassen. Neue Alarme melden, wenn diese Prüfung nicht laufen kann.

## [v1.24.1](https://github.com/krt-profit/basetool/releases/tag/v1.24.1) - 2026-11-13

### Changed

- **aUEC-Aufträge.** Das Formular hat nummerierte Abschnitte und zählt die Zeichen im optionalen Kommentar.
  Unten stehen der eingegebene Zielbetrag und der gewählte Auftraggeber.

- **Darstellung.** Reiterleisten haben mehr Abstand zum Inhalt. Ansichtsumschalter wie „Material /
  Items“ sitzen in der Werkzeugleiste im gemeinsamen Listenrahmen. Dialoginhalte haben einen
  einheitlichen Abstand zum Titel.

- **Lagerübersicht.** Der Hinweis erklärt, welche Bestände in die Übersicht einfließen.

- **aUEC-Aufträge.** Beim Anlegen ist der Profit-Bereich als bearbeitende Einheit vorausgewählt,
  wenn er zur Auswahl steht.

- **Missionsvorlagen.** Ziele lassen sich in kompakten Zeilen bearbeiten. Auf breiten Bildschirmen
  stehen Ablauf und Einheitenplanung daneben, auf schmalen darunter.

### Fixed

- **Aufträge.** Die Auftragsliste zeigt wieder ihre Überschrift. Im leeren Kommentarfeld beim Anlegen eines aUEC-Auftrags steht ein Hinweis.

- **Aufträge.** Die Aktionsleiste folgt den abgerundeten Ecken des Auftragsformulars.

## [v1.24.0](https://github.com/krt-profit/basetool/releases/tag/v1.24.0) - 2026-11-13

### Added

- Material and item orders support Staffel participation, direct responsibility transfer, and cancellation and reopening on the order page.

- Requesters can adjust remaining material and item need after a partial handover while retaining booked work and history.

- Add aUEC orders to the shared workspace with exact reported holdings and recoverable Bank-free provision.

- **aUEC commitments.** Responsible Profit units and supporting Staffeln can record planned contributions on the order. Explicitly attributed fresh provision reduces the open commitment once, with a retained history of revisions and endings.

- **aUEC settlement.** Record returns, shortages, releases and payments from the order. Reassign the same holder's funds between orders and correct linked amounts or identities with the original history retained.

- **Kartellbank.** Die Buchungsanträge zeigen bei verknüpften Zahlungen den tatsächlichen Einzahler oder Empfänger getrennt vom Antragsteller. Halterumbuchungen und die Autorisierung vorhandener Mittel laufen über dieselbe Antragsliste.

- Selected aUEC order payments use the existing Bank request and approval flow. The order tracks waiting payments and available funds, and a confirmed Bank decision applies the linked order effect once.

- **Katalog.** Ein Gegenstand, der im Spiel noch nicht erhältlich ist, lässt sich jetzt ausblenden:
  Er verschwindet aus den Auswahllisten von Lager, Aufträgen, Bedarf & Spenden und Materialbörse
  und kann nicht neu gebucht, angeboten oder bestellt werden. Bestehende Einträge behalten ihn.
  Admins blenden ihn auf der neuen Seite „Gegenstände“ neben der Sternenkarte aus und wieder ein.

- **Aktive Org-Einheit bleibt gespeichert.** Die zuletzt gewählte Einheit gilt auch nach dem nächsten
  Login. Wechselst du sie in einem Tab, laden deine anderen offenen Tabs mit der neuen Einheit neu.

- **Raffinerie: Einheit je Auftrag.** Die Auftragsliste zeigt in jeder Zeile, zu welcher Einheit ein
  Auftrag gehört – auch unter „Meine Aufträge", die unabhängig von der gewählten Einheit alle deine
  Aufträge listet.

- **Bank: Konto je eigenem Antrag.** „Meine Anträge" in der Org-Einheiten-Bank zeigt zu jedem Antrag
  das Konto und dessen Einheit, denn die Liste umfasst alle deine Anträge, egal welche Einheit
  gewählt ist.

- **Missionsvorlagen.** Offiziere und Einsatzleiter können Ziele, Ablaufschritte und Einheiten als
  Vorlagen für ihre Organisationseinheiten anlegen, bearbeiten und löschen.

- Mission planners can save the reusable plan of a readable mission as a template in an org unit
  they manage.

- Beim Anlegen eines Einsatzes können Ziele, Ablauf und Einheiten aus einer Vorlage der verantwortlichen Org-Einheit übernommen und vor dem Speichern bearbeitet werden.

- **Fußleiste.** Changelog und Forumdiskussion sind direkt verlinkt. Auf dem Smartphone findest du beide Links unten im Menü.

- **P4K-Prüfung.** Zusammengehörige Fälle lassen sich gemeinsam bearbeiten. Das Review zeigt die Herkunft der Kandidaten und bietet passende Verknüpfungen und Zusammenführungen direkt an. Offene Vorschauen bleiben bei unveränderten Daten auch nach einem Live-Update sichtbar.

### Changed

- **Job orders.** Material, item and aUEC orders share the same overview, filters and detail workspace. Current unit responsibilities and relationships determine which orders you can see and work on.

- **Überweisungsgebühren.** Bankbuchungen verwenden eine einheitliche Gebührenbasis für Gebühr und Abbuchung. Gespeicherte Gebührenraten bleiben auch nach einer zentralen Änderung unverändert berechenbar.

- Job orders use the active Profit hierarchy for responsibility and current unit writers for creation. Invalid responsibilities retain reading and immediate transfer recovery while other processing and linked-stock changes wait; ended material promises keep their history.

- Material promises show the still-uncovered contribution and credit explicitly attributed provision once. Readable history distinguishes capacity reductions, corrections and later stock use or loss; concurrent edits preserve independently changed contributions. Connected stock corrections require the same Inventory write permissions as ordinary stock changes.

- The provision picker offers currently suitable open promises under the member's current writer permissions; final booking checks permissions and versions again.

- Original-quality corrections follow the page language's number formatting while preserving the declared quality.

- MATERIAL/ITEM orders show the same permitted facts in lists, number search, detail and linked views, with remembered scope/type filters and recorded unit relationships. Processing, enrollment and independently private data retain their own permissions.

- Order creation uses current unit permissions and opens the returned order's central detail page.

- Order collections retain full permitted stock facts and enable changes only with the relevant Inventory rights.

- The E2E harness accepts a task-local path for its generated synthetic realm, keeping isolated test artifacts outside a checkout.

- Inventory and mission handlers use focused internal modules with unchanged routes, permissions and independent edit versions. Role and squadron caches now hold immutable read models.

- **Build.** Gradle auf 9.9.1 aktualisiert.

- aUEC order actions select Kartellbank by default and offer a Bank-free choice per operation. Use the collection and designated requester accounts for deposit, delivery and return, and recover or repair submitted Bank attempts from the order.

- **Lager.** Beim Einbuchen lassen sich auch Items ohne Blueprint wählen: FPS-Waffen,
  Waffenaufsätze, Rüstung, Jetpacks, Schiffskomponenten und -waffen, Mining- und Salvage-Module,
  Lagerbehälter sowie Loot und Sammelobjekte. Kleinkram wie Magazine, Munition, Pens, Essen und
  Trinken bleibt außen vor, solange ihn kein Blueprint herstellt; Aufträge bleiben bei Items mit
  Blueprint.

- **Neues Aussehen (Design 3.0).** Das Basetool trägt jetzt die Farben und abgerundeten Ecken des
  neuen Designs von das-kartell.org: blaugraue Flächen, hellere Kacheln in Boxen und Boxtitel mit
  orangem Akzent. Gestapelte Boxen und Kacheln heben sich klarer voneinander ab; Anmeldeseite,
  PDF-Exporte und Wartungsseite folgen ebenso.

- **Materialbörse.** Items ohne Blueprint lassen sich jetzt anbieten und suchen: alles, was das
  Lager bucht, etwa Waffen, Rüstung, Schiffskomponenten und Loot. Ein solcher Lagerposten lässt
  sich über „Für Börse freigeben" auf die Börse stellen, statt abgelehnt zu werden.

- **Deaktivierte Einheiten.** Mitgliedschaften, Leitungssitze und Häkchen in einer deaktivierten
  Einheit geben keine Sicht, keine Rechte und keine Benachrichtigungen mehr, bis sie wieder aktiviert
  wird. Ihre Daten zählen nicht mehr zu „Alle meine Org-Einheiten"; eigene Einträge bleiben für ihre
  Eigentümer sichtbar.

- **Mitgliedersuche organisationsweit.** Auswahlfelder und Mitgliederliste finden jetzt alle
  Mitglieder der Organisation, unabhängig von deiner Staffel und der gewählten Einheit; andere
  Mitglieder siehst du weiterhin nur mit Namen, Rang, Staffeln und Beschreibung.

- **Rechte nur mit KRT Member.** Ohne die Rolle „KRT Member" geben Mitgliedschaften keinerlei Rechte
  mehr – auch keine Logistiker- oder Einsatzleiter-Häkchen. Ausgeschiedene Mitglieder sehen und
  ändern keine Daten ihrer früheren Einheiten mehr, und die Einheitenauswahl bleibt für sie leer.

- **Org-Einheiten-Bank folgt der Auswahl.** Kontoverantwortliche sehen Einstellungen, Freigaben und
  „Anträge an unsere Konten" eines Staffel-, SK- oder Bereichskontos nur, solange dessen Einheit
  oder „Alle meine Org-Einheiten" gewählt ist. KRT-Konto, Kartellbank und Sonderkonten bleiben
  unabhängig davon.

- **Material-Claims folgen der Auswahl.** Auch Admins ändern bei gewählter Einheit nur noch die
  Claims dieser Einheit oder die Claims auf Aufträgen des gewählten Spezialkommandos.

- **Rechte folgen der Auswahl.** Mit einer gewählten Einheit wirken Logistiker-, Einsatzleiter- und
  Leitungsrechte nur in dieser Einheit, auch für Admins. Für Aufträge, Einsätze oder Operationen
  einer anderen Einheit wählst du diese oder „Alle meine Org-Einheiten".

- **Admins: Einsätze der gewählten Einheit.** Mit gewählter Einheit verwalten Admins nur noch deren
  Einsätze samt Besitzerwechsel und Finanzeinträgen, Einsätze ohne Einheit nur ohne Auswahl.
  Besitzer und Mitverwalter behalten ihre Rechte unabhängig von der Auswahl.

- **Admins: Kontoeinstellungen der gewählten Einheit.** Zielkontostand, Sichtbarkeit und
  Freigabe-Limits eines Staffel-, SK- oder Bereichskontos ändern Admins bei gewählter Einheit nur
  noch für deren Konto. Die Bankleitung setzt Freigabe-Limits weiter unabhängig von der Auswahl.

- **Admins: Bedarf & Spenden der gewählten Einheit.** Mit gewählter Einheit verwalten Admins
  Bedarfe und eingehende Spenden nur noch dieser Einheit, ohne Auswahl weiter die aller Einheiten;
  die Einheiten-Einstellungen der Administration zeigen und ändern weiter alle Einheiten. Die Reiter
  „Eingehende Spenden" und „Statistik" sowie „Bericht" im Ankauf bleiben allen, die sie öffnen
  dürfen, unabhängig von der Auswahl erhalten; nur Verwaltung und Listen folgen ihr.

- **Lager und Materialbörse.** Comp-Boards wie DCHS-01 bis DCHS-07, Server Blades, Passcode Disks,
  Keycards, Zugangskarten und Datenlaufwerke lassen sich als Item einbuchen, anbieten und suchen,
  auch ohne Blueprint.

- **Lager: „Globales Lager" heißt jetzt „Einheitslager".** Die Ansicht zeigt nur den gemeinsamen
  Bestand der eigenen Einheiten, nicht alles, was nicht persönlich ist; der neue Name sagt das.
  Adresse, Favoriten und Startseite bleiben unverändert.

### Fixed

- **Sternenkarte.** Die Objekt- und Verknüpfungslisten kennzeichnen ihren Ladezustand für Bildschirmleser auch bei schnellen Filterwechseln korrekt.

- Bestehende Materialeintragungen bleiben für berechtigte eigene Staffelwriter bearbeitbar, auch wenn eine andere Einheit den Auftrag verantwortet. Claim-Aktionen und Sortiergriffe folgen den konkreten Auftragsrechten.

- Explicit deletion of a valid material or item order also handles archived material promises and retains the deletion audit. Invalid responsibility still blocks every deletion effect.

- Personal data exports include the recorded end time of the member's material promises, including archived promises.

- Die Zusammenführungs-Vorschau beim Einbuchen im Lager antwortet wieder zuverlässig, ohne eine Schreibtransaktion vorauszusetzen.

- Operational cleanup and restore checks preserve failure outcomes and their previous success timestamp. Drift checks also cover installed operational units and companion files.

- Structured logging masks credentials before JSON serialization, and Keycloak integration responses have explicit byte limits.

- The OTP setup QR image has a localized description for assistive technology.

- Reference-data caches use separate size-based admission budgets; large catalogue responses remain complete.

- Role administration rejects stale permission and description edits independently; announcement reads no longer create rows and concurrent first writes retain a single current banner.

- Exchange change sets remove every undeclared field even after the warning limit, and concurrent DPoP proof claims respect the global capacity.

- Nested transactions keep their live updates and cached reads separate; leadership and refinery overview counters use batched reads.

- Bank PDF exports retain complete histories while rendering posting batches and streaming the finished download from private temporary storage.

- Blueprint batch failures preserve the staged selection and return the backend error. Superseded searches cannot replace newer results; a completed save reports display-refresh failures without repeating the write.

- Session-loss fallbacks reach login consistently. Bank and audit downloads and P4K uploads use bounded streaming, with backend limits covering response completion.

- Purchasing CSV preserves delimiters, quotes and line breaks; import catalogue text columns as text in spreadsheet tools.

- Filter and overflow actions keep their full touch targets when optional component styles load independently.

- **Exchange Undo.** Entries changed during a lock wait are skipped, preserving later stock changes.

- ITEM orders and previews keep their material requirements consistent. Recipe changes during a save cause a conflict, and unrepresentable quantities are refused instead of being stored or shown incorrectly.

- Correcting a retained SCU portion's quality preserves every allocation and keeps each split row within its physical stock, including minimal 0.001 slices.

- **Inventory.** Reading older stock without stored quantity composition preserves the row's version, preventing a read from invalidating a pending stock edit.

- Order pages refresh Staffel enrollment options when a peer changes the order status.

- Order closure clears obsolete Inbox prompts even when the status changes again before delivery.

- Update the aUEC order's status for other viewers while their money dialog is open, preserving its draft.

- **Bedarf & Spenden.** Die Item-Auswahl beim Bedarf, beim Anmelden und beim Erfassen einer Spende
  sucht jetzt serverseitig und findet jedes buchbare Item; bisher endete die Liste nach 500
  Einträgen. Ein neu geöffnetes „Spende erfassen“ übernimmt außerdem nicht mehr unbemerkt den
  Spender der vorigen Erfassung.

- **Runde Ecken.** Tabellen, der Lager-Baum und Auswahllisten zeichnen nicht mehr eckig über den
  abgerundeten Rahmen ihrer Box; Tabellenköpfe unter einer Werkzeugleiste bleiben gerade.

- **Runde Ecken in Materialbörse und Blueprint-Sammlung.** Liste und Detailbereich zeichnen keine
  eigenen Rundungen mehr in die gemeinsame Box: Die Trennlinie verläuft gerade bis zum Rand, die
  Box behält ihre runden Ecken, und die Liste reicht immer bis zum unteren Rand.

- **Lager-Baum.** Die letzte sichtbare Zeile – eine zugeklappte Gruppe, ein geschlossener Stack
  oder eine Notiz – zieht keine eigene Linie mehr auf den unteren Rahmen; die Unterkante ist wieder
  so schmal wie die übrigen Kanten.

- **Aktive Org-Einheit.** Ohne gewählte Einheit zeigen Auswahlfeld, Titel und Dashboard jetzt
  „Alle meine Org-Einheiten" statt der Heimat-Staffel, passend zu den angezeigten Daten. Die Auswahl
  springt nicht mehr zurück, und eine gewählte Einheit zeigt überall nur noch deren Daten.

- **Anlegen ohne gewählte Einheit.** Lager, Hangar, Missionen, Operationen und Raffinerie wählen bei
  „Alle meine Org-Einheiten" keine Einheit mehr still vor; du entscheidest, wem der neue Eintrag
  gehört.

- **Hangar-Schnittstelle.** Die ungenutzte Schiffsliste `GET /api/v1/hangar/ships` ist entfernt. Sie
  lieferte Besitzer, Standort und Einsatzbereitschaft jedes Schiffs der eigenen Org-Einheiten ohne
  das Offiziersrecht, das die Org-Einheitsübersicht dafür verlangt.

- **Lager-Vormerkungen auf fremde Einsätze.** Ist Bestand für einen Einsatz vorgemerkt, den du nicht
  sehen darfst, zeigt das Lager nur noch „Unbekannter Einsatz" statt Name und Startzeit — in allen
  Lageransichten, in „Mein Lager", bei Aufträgen und in der Schnittstelle für verbundene Anwendungen.

- **Leitung nur in der gewählten Einheit.** Ränge, Bereichsrollen, SK-Leitung, Kommandogruppen und
  SK-Mitglieder änderst du nur noch in der Einheit, die unter „Aktive Org-Einheit" gewählt ist,
  oder ohne gewählte Einheit – auch als Admin. Ein gewählter Bereich oder die Organisationsleitung
  umfasst nur diese Einheit selbst, und die Mitgliederseite eines SK öffnet sich nur, wenn dieses SK
  oder keine einzelne Einheit gewählt ist.

- **Leitungsrechte nur mit KRT Member.** Ohne die Rolle „KRT Member" gibt ein Leitungssitz keine
  Ernennungs-, Kommandogruppen- oder SK-Mitgliederrechte mehr.

- **SK-Leiter und Leitungssitze.** Als SK-Leiter änderst oder entfernst du weder deine eigene Zeile
  noch die eines anderen SK-Leiters; ihre Logistiker- und Einsatzleiter-Häkchen siehst du dort nur
  noch. Den Leitungssitz setzen weiterhin der Bereichsleiter oder ein Admin.

- **Live-Aktualisierung nach entzogenem Zugriff.** Ein offener Tab zeigt nicht mehr an, wer eine
  Seite gerade bearbeitet oder wann sie sich ändert, sobald du sie nicht mehr sehen darfst – etwa
  nach dem Austritt aus einer Einheit oder wenn eine Mission intern wird. Die Live-Verbindung prüft
  deinen Zugriff dafür regelmäßig neu.

- **Einsatz einer Operation zuordnen.** Einen Einsatz kannst du nur noch einer Operation zuordnen,
  die du auch bearbeiten darfst, also als Missionsmanager ihrer Org-Einheit. Die Auswahl bietet nur
  diese Operationen an; eine bestehende Zuordnung bleibt beim Speichern erhalten.

- **Benachrichtigungen nur mit KRT Member.** Hinweise an die Leitung, die Leads, Logistiker und
  Einsatzleiter einer Einheit, an alle Sitzinhaber, an Kontoverantwortliche und an die OL als
  Freigebende erreichen nur noch Mitglieder mit der Rolle „KRT Member". Ausgeschiedene Mitglieder
  erhalten keine neuen Hinweise ihrer früheren Einheiten mehr.

- **Bank: ruhende Kontoberechtigungen.** Neue, korrigierte und freigegebene Buchungsanträge eines
  Kontos melden sich nur noch bei Berechtigten, die die Rolle „Bank Employee" haben. Eine
  Berechtigung ohne diese Rolle benachrichtigt niemanden mehr.

- **Neue persönliche Einträge.** Ein neues Schiff, ein Lagereintrag oder ein Raffinerieauftrag landet
  ohne eigene Auswahl nur dann in der gewählten Einheit, wenn du dort direkt Mitglied bist – nie in
  einer Einheit, die du nur über die Leitung erreichst.

- **Schiff für ein Mitglied anlegen (Admin).** Die Einheit kommt nur aus den Mitgliedschaften des
  Mitglieds; die eigene gewählte Einheit des Admins entscheidet nie mit.

- **Herstellung erfassen: „Buchen in OrgUnit".** Vorausgewählt ist die gewählte Org-Einheit, wenn der
  Eigentümer dort Mitglied ist, sonst seine einzige Einheit. Passt nichts davon, zeigt das Feld
  „-- Bitte wählen --", und gebucht wird erst nach einer Auswahl, nicht mehr still in die erste
  Einheit der Liste.

- **Raffinerie-Liste: „Einlagern".** Der Link erscheint nur noch bei eigenen Aufträgen und für
  Logistiker der Einheit des Auftrags, nicht mehr bei Aufträgen anderer Mitglieder.

- **Bedarf & Spenden: verknüpfter Auftrag.** Die Verknüpfung eines Bedarfs mit einem Auftrag geht
  nur noch an die Logistiker und die Leitung der Einheit, die den Bedarf angelegt hat; der
  Spendendialog im Lager schickt sie anderen Mitgliedern nicht mehr mit.

- **Lager-Baum.** Gruppen und Stacks lassen sich auch per Tastatur auf- und zuklappen: Der Pfeil
  ist eine Schaltfläche mit Fokusrahmen, die Screenreadern sagt, ob die Ebene offen ist. Auf
  Touch-Geräten ist ihre Trefferfläche so groß wie die der übrigen Schaltflächen.

- **Datenschutzerklärung.** Die Buchstaben im Inhaltsverzeichnis (a., b., …) sind jetzt orange wie die Kapitelnummern.

- **Mein Lager.** Der Auswahlhaken eines Eintrags trägt jetzt einen Namen („Eintrag auswählen"),
  den Screenreader vorlesen und der beim Darüberfahren erscheint.

- **Mein Lager.** Der Haken einer Gruppe markiert nur noch ihre geladenen Einträge und klappt die
  Gruppe nicht mehr mit auf oder zu.

- **Mein Lager.** Der Haken einer Gruppe markiert alle ihre Einträge der gefilterten Ansicht, auch
  in noch nicht geöffneten Stapeln; die Gruppe bleibt dabei zugeklappt.

- Bankleitung und Organisationsleitung sehen in „Anträge an unsere Konten“ jeweils die KRT-Anträge ihrer Freigabestufe. Wartet ein Antrag ohne freigabeberechtigten Kontoverantwortlichen, erhält die Administration einen Hinweis.

- Ein Bereich hat höchstens einen Bereichsleiter. Änderungen an diesem Rang setzen die Berechtigung der Organisationsleitung oder der Administration voraus.

- Einheitenlose Lagereinträge werden bei der ersten aktiven Mitgliedschaft übernommen, auch wenn das Mitglied bereits einer deaktivierten Einheit angehört.

- **Operation payouts.** Confirming a payout protects the mission links, attendance and finances that determine all shares until the paid-out marks are reversed.

- **Missions.** Search, pickers and upcoming missions respect parent visibility. Participant notifications follow the member's current access, including after a transfer or a visibility change.

- Beim Umbuchen im Lager und beim Einlagern von Raffinerieausbeute ist die aktive Org-Einheit vorausgewählt, sofern sie als Ziel infrage kommt. Bei mehreren Zielen ohne passende aktive Einheit ist eine Auswahl erforderlich.

- Für persönliche Einträge stehen nur aktive Einheiten zur Auswahl, denen das Mitglied mit der Rolle `KRT Member` direkt angehört.

- Beim Entfernen einer Mitgliedschaft mit Leitungssitz wird auch der Sitzentzug im Audit protokolliert und die zugehörige Meldung geprüft.

- Die Ankauf-Seite zeigt Pause und Fortsetzung nur für den erlaubten Geltungsbereich. Einheitsleitungen können den Ankauf ihrer Einheit wieder fortsetzen.

- Bestandsmeldungen für einen Bedarf nennen die aktuell zuständige Einheit, wenn der verknüpfte Auftrag übertragen wurde.

- Die Exchange-Sandbox zeigt den Auftragsbedarf für das vorgesehene Testkonto wieder an.

- Einsätze, Operationen und persönliche Einträge können nur aktiven Org-Einheiten neu zugeordnet werden. Bestehende Einträge bleiben bearbeitbar und können in eine aktive Einheit verschoben werden.

- **aUEC-Aufträge.** Bei gewählter Org-Einheit berücksichtigt die Kartellbank diese Auswahl für die Kontosicht und Anträge auf Abbuchung oder Nutzung vorhandener Bankmittel.

### Security

- Preserve the acting member's permitted order scope for external exchange stock allocations and book-in earmarks.

- Beim Zusammenführen von Konten werden unvereinbare Mitgliedschaften vor dem Schreiben der Discord-Verknüpfung abgelehnt. Das Auditprotokoll zählt entfernte Duplikate.

- Neue Lagerreservierungen können nur Einsätze auswählen, die für das schreibende Mitglied sichtbar sind. Bestehende Reservierungen lassen sich weiterhin bearbeiten und entfernen.

- Benachrichtigungen zu Einheiten bleiben im vorgesehenen Empfängerkreis. Rollenabhängige Hinweise werden beim Entzug ihrer letzten Berechtigung aus dem Posteingang entfernt.

- Glocke, Posteingang und Dashboard zeigen bei Benachrichtigungen mit Einheitsbezug die zuständige Einheit.

- Rollenberechtigungen werden gegen die zulässigen Werte geprüft. Unbekannte gespeicherte Werte verleihen keine Berechtigungen.

## [v1.23.4](https://github.com/krt-profit/basetool/releases/tag/v1.23.4) - 2026-11-10

### Added

- **Sync-Berichte (Admin).** Der SC-Wiki-Tab listet die im Wiki doppelt geführten Hersteller; ein
  Admin wählt dort, welcher Wiki-Eintrag die Hauptverknüpfung ist.

### Fixed

- E2E harness: a timed-out or interrupted `docker compose` step now stops the whole process tree it started before retrying, so two builds no longer compete for the Docker VM; every attempt writes its own log under `frontend/build/e2e/`.

- **SC-Wiki-Abgleich.** Hersteller, die das Wiki doppelt führt, blockieren den Abgleich nicht
  mehr: Der zweite Eintrag wird ein Alias, sodass Wiki-Gegenstände an beiden Einträgen ihren
  Hersteller finden. Ein Hersteller mit neuer Wiki-Kennung wird automatisch umgehängt, und die
  drei Aztalan-Beinpanzer bekommen ihre Bauplan-Details wieder.

- **Lager: Markierte ausbuchen.** Ein Eintrag mit einer zugesagten Spende wird beim gesammelten
  Ausbuchen nicht mehr gelöscht; das Ausbuchen bricht wie beim einzelnen Eintrag ab, bis die Zusage
  zurückgezogen ist, und es wird nichts ausgebucht.

- **Einsätze.** Wird das Konto eines Mitglieds gelöscht, dessen Schiffe in Einheiten eingeplant
  sind, erfahren die Einsatzleitung und die verantwortliche Person eines noch offenen Einsatzes jetzt
  davon. Jede betroffene Einheit verliert das Schiff mit einem Eintrag im Aktivitätsprotokoll, und ein
  gerade offenes Bearbeitungsformular der Einheit erkennt die Änderung.

- **Materialbörse.** Ein Angebot, das freigegeben wird, während seine Lagerzeile gelöscht wird
  (Globales Lager leeren, Sammel-Ausbuchen, Massen-Umbuchen, Kontolöschung), verschwindet nicht
  mehr unprotokolliert: Es steht als entfernt im Audit-Log, oder die Freigabe wird abgelehnt, weil
  die Zeile nicht mehr existiert. Ein dabei zurückgezogenes Angebot meldet Interessenten nicht ein
  zweites Mal als weg.

- **Lager.** Sammel-Ausbuchen, Massen-Umbuchen, „Gestohlen" markieren, Org-Einheit- und
  Pool-Wechsel, eine Material-Übergabe, eine Produktionsbuchung und eine Spendenzusage auf eine
  Lagerzeile, die gleichzeitig gelöscht wird, antworten mit „nicht gefunden" statt mit einem
  Serverfehler. Der Empfang einer Spende aus einer solchen Zeile bucht die Menge in den Pool.

## [v1.23.3](https://github.com/krt-profit/basetool/releases/tag/v1.23.3) - 2026-11-10

### Changed

- **Abhängigkeiten.** Jackson 2.23/3.3, OpenTelemetry 1.68, Flyway 13.12.1, Bucket4j 8.22,
  Guava 33.8, commonmark 0.32 und json-schema-validator 3.0.9 sowie aktuelle Images für
  Alertmanager 0.35, Redis 8 und Keycloak 26.8. Keine Änderung an Oberfläche oder Konfiguration.

- **Build und CI.** Gradle 9.9, Checkstyle 14.4, Error Prone 2.52, Spotless 8.11,
  OpenAPI Generator 7.27, Redoc 3.1, zizmor 1.32, ansible-lint 26.11 und community.general 14.

### Fixed

- **Rohstoffpreise.** Der stündliche UEX-Abgleich läuft wieder vollständig durch. UEX führt an
  20 Orten ein Gegenstands- und ein Rohstoff-Terminal mit gleichem Namen; beide bekommen jetzt
  eine eigene Zeile, sodass jeder Preis sein Terminal findet und veraltete Preise wieder
  aufgeräumt werden.

- **SC-Wiki-Abgleich.** Rohstoffe, Baupläne, Hersteller und Gegenstände werden wieder vollständig
  übernommen: Die Rohstoff-Stufe kommt als Seltenheit (gewöhnlich bis legendär), leere Wiki-Felder
  brechen keine Bauplan-Details mehr ab, Hersteller mit geteiltem Namen oder Kürzel gelten nicht
  mehr als mehrdeutig, und die Gegenstandslisten werden in einer festen Reihenfolge abgerufen, sodass
  keine Einträge mehr doppelt kommen oder fehlen.

- **Exchange-API-Doku.** Die Doku nennt jetzt `sourceAccountId` als Zielkonto einer Einzahlung und
  zeigt ein Beispiel dafür. Außerdem steht dort, dass `inputQuantity: 0` bei Raffinerieaufträgen
  „Einsatzmenge unbekannt“ bedeutet und ein Entwurf solche Zeilen weglässt.

- **Bilder in Beschreibungen.** Ein Bild mit fremder Adresse in Ankündigungen, Missions- und
  Börsenbeschreibungen erscheint jetzt als Link zum Bild statt als kaputtes Bild. Die Seite lädt
  weiterhin nichts von fremden Servern.

### Security

- **Trusted Types.** Die Seiten erzwingen jetzt, dass Skripte HTML nur über die beiden geprüften
  Wege einfügen. Das schützt zusätzlich gegen eingeschleusten Code. Für Mitglieder ändert sich
  nichts; einzelne Browser-Erweiterungen oder die Seitenübersetzung können auf unseren Seiten
  eingeschränkt sein.

## [v1.23.2](https://github.com/krt-profit/basetool/releases/tag/v1.23.2) - 2026-11-09

### Fixed

- The SC Wiki vehicle sync no longer tries to insert a second ship type for a Wiki variant that shares its name with a stored one (e.g. "Hammerhead" GS, "Polaris", "Skylark"); it reports an identity conflict instead of failing with duplicate-key errors in Postgres.

- The Grafana "App errors & warnings" panel loads again: Loki accepts query results up to 64 MiB, so a range holding stack traces no longer times out with an empty panel.

- The SC Wiki vehicle sync marks vehicles removed from the Wiki again: a Wiki variant that shares its name with a sibling (e.g. "Hammerhead" GS, "Skylark" Display) no longer leaves the run incomplete and so no longer stops the cleanup.

## [v1.23.1](https://github.com/krt-profit/basetool/releases/tag/v1.23.1) - 2026-11-09

### Changed

- **Katalog-Namen.** Hersteller, Gegenstände, Schiffe, Materialien und Orte erscheinen auf jeder
  Seite mit ihrem englischen Spielnamen, auch auf deutschen Seiten; Schiffsbeschreibungen kommen
  auf Englisch. Der P4K-Import speichert die deutschen Texte weiter, sie werden nur nicht angezeigt.

### Fixed

- **Rohstoffpreise.** Der UEX-Abgleich übernimmt die Rohstoffpreise wieder. SCU-Mengen über rund
  2,1 Milliarden ließen den ganzen Preisabruf und damit den Job `uex_sync` scheitern; sie werden
  jetzt vollständig gespeichert (Migration V375).

- **Deployment.** Ändert ein Release nur die gerenderte Umgebungsdatei eines Dienstes
  (`env.d/<dienst>.env`), startet `deploy.sh` diesen Dienst jetzt neu – App-Dienste im geprüften
  Neustartfenster, Monitoring-Dienste beim Monitoring-Abgleich. Bisher lief der Container mit der
  alten Umgebung weiter, bis ihn jemand von Hand neu startete.

## [v1.23.0](https://github.com/krt-profit/basetool/releases/tag/v1.23.0) - 2026-11-09

### Added

- **Katalogdetails.** Materialien, Schiffe, Gegenstände und Baupläne zeigen zusätzliche Wiki-Angaben mit Quelle und Spielstand und aktualisieren sich nach dem Abgleich.

- **Sync-Berichte.** Dauerhafte Laufberichte unterscheiden vollständige, teilweise und fehlgeschlagene Abgleiche und zeigen gelesene, angewendete und übersprungene Datensätze.

- **Audit-Log: neuer Reiter „Katalog".** Jede Admin-Änderung an den Stammdaten (Materialien,
  Kategorien, Aliasse, Standorte, Terminals, Ladedocks, Sternensysteme, Häufigkeiten, Tätigkeiten,
  Sichtbarkeit von Herstellern und Schiffstypen), das Löschen von Sync-Berichten sowie P4K-Vorschau
  und P4K-Import werden protokolliert, filterbar und exportierbar (REQ-AUDIT-001/002, REQ-P4K-046).
  Jeder beendete UEX- und SC-Wiki-Sync-Lauf erscheint dort als Zusammenfassung mit Ergebnis und
  Zählern.

- **P4K-Import: Abgleich verschwundener Datensätze.** Ein vollständiger Katalog markiert Items,
  Schiffe, Hersteller, Rohstoffe und Blaupausen, die er nicht mehr enthält, als „nicht mehr im
  Spiel“; sie verschwinden aus allen Auswahllisten, bestehende Einträge im Lager, Hangar, in
  Aufträgen und Einsätzen zeigen einen Hinweis. Über 5 % pro Typ nur mit „Markierung trotzdem anwenden“
  (REQ-P4K-011…013).

- **P4K-Import: Läufe, Änderungsbericht und Prüfliste.** Die Admin-Seite listet die angewendeten
  Läufe, zeigt je Lauf und je Vorschau den filterbaren Änderungsbericht und die offenen Prüffälle,
  die sich behalten oder ausblenden lassen (REQ-P4K-014…016).

- **P4K-Import: Hinweis „P4K-Import fällig“.** Die Admin-Seite zeigt einen Hinweis, sobald UEX oder
  das SC Wiki eine neuere Spielversion melden als der letzte angewendete Import; nach 7 Tagen warnt
  das Monitoring (REQ-P4K-047, REQ-OBS-022).

- **Monitoring: Dashboard „P4K catalogue“.** Kennzahlen des letzten Laufs je Typ, unbekannte Grade
  und Klassen, der Anteil Items ohne Klasse, markierte Datensätze, offene Prüffälle und abgelehnte
  Uploads, mit Warnungen bei Auffälligkeiten (REQ-OBS-022).

- **P4K-Import: Standard-Loadouts und Lackierungen.** Der Import speichert für jeden bekannten
  Schiffstyp den Port-Baum seines Standard-Loadouts mit den vorinstallierten Items und verknüpft
  Lackierungen mit den Schiffstypen, auf die sie passen; unvollständig gelesene Loadouts stehen im
  Änderungsbericht (REQ-P4K-040, REQ-P4K-041).

- **Exchange: Lagerorte tragen ihre Sternkarten-GUID.** Ein Lagerort, der mit einem Objekt der
  P4K-Sternkarte verknüpft ist, liefert dessen GUID zusätzlich zur UEX-Verknüpfung an angebundene
  Apps; Apps können einen Ort damit auch beim Schreiben eindeutig benennen (REQ-P4K-037).

- **Sternenkarte aus dem P4K.** Der P4K-Import übernimmt den Ortsbaum des Spiels (Systeme, Planeten,
  Monde, Stationen, Sprungpunkte, POIs) und verknüpft die UEX-Orte damit; mehrdeutige Treffer landen
  in der Prüfliste. Sichtbar ist nur, was in einem live verfügbaren System liegt (REQ-P4K-034…038).

- **Admin-Seite „Sternenkarte“.** Admins sehen die Objekte mit ihrer Sichtbarkeit, können sie
  ausdrücklich ein- oder ausblenden, UEX-Orte von Hand verknüpfen und auf einem sichtbaren Objekt
  einen neuen Lagerort anlegen; jede Änderung landet im Audit-Log (REQ-P4K-046).

- **Lagerorte zeigen ihren Spielnamen.** Ein mit der Sternenkarte verknüpfter Lagerort zeigt in der
  Admin-Liste zusätzlich seinen Namen aus dem Spiel in der Seitensprache (REQ-P4K-037).

- **Shops aus dem P4K.** Der P4K-Import übernimmt die Shops des Spiels mit Ort, Art und Marke und
  verknüpft jeden über seinen Ort und Namen mit einem UEX-Terminal; mehrdeutige oder fehlende
  Treffer landen in der Prüfliste. Preise und Bestand kommen weiter von UEX (REQ-P4K-042, REQ-P4K-043).

- **„Erhältlich bei“ am Gegenstand.** Die Gegenstandsansicht nennt die Shops, deren Artikelliste
  aus den Spieldateien ihn führt; ohne bekannte Liste steht dort „unbekannt“, nie „nicht erhältlich“
  (REQ-P4K-044).

- **Admin-Seite „Shops“.** Admins sehen die Shops mit ihrer Terminal-Verknüpfung und können sie von
  Hand setzen, lösen oder an den Import zurückgeben; jede Änderung landet im Audit-Log
  (REQ-P4K-046).

- **Audit-Log Rollen & Mitglieder.** Anlegen, Bearbeiten, Deaktivieren und Reaktivieren von
  Staffeln, Spezialkommandos, Bereichen und der Organisationsleitung, die Freigabe für
  Auftragsbearbeitung und jede Änderung der übergeordneten Einheit werden jetzt protokolliert.

- **Verbundene Apps: eigener Schalter für die Kartellbank.** Admins schalten die Bank im
  Datenaustausch getrennt vom globalen Schalter ein und aus; er ist anfangs aus. Solange er aus ist,
  antwortet jeder Bank-Pfad `503 BANK_EXCHANGE_DISABLED`, die übrigen Bereiche laufen weiter. Jede
  Änderung steht im Audit-Log und benachrichtigt Admins und Bankleitung (REQ-BXCH-006).

- **Monitoring: Bank im Datenaustausch.** Neue Zähler, die Alerts `BankExchangeNotFoundSpike`,
  `BankExchangeOpenRequestCapHit` und `BankExchangeSwitchChanged` sowie eine Zeile „Bank" im
  Exchange-Dashboard (REQ-OBS-024).

- **Rollen werden im Basetool vergeben.** Admins vergeben und entziehen Admin, KRT Member, Bank Employee und Bank Management auf der Mitgliederseite (Reiter *Rollen*), die Bankleitung vergibt Bank Employee unter *Bank-Mitarbeiter*. Jede Änderung wird protokolliert und dem Mitglied mitgeteilt; der letzte aktive Admin behält seine Rolle.

- **Notfallzugang für Admins.** `APP_BOOTSTRAP_ADMIN_SUBS` nennt Keycloak-Subjects, die beim Login die Admin-Rolle erhalten, solange kein aktiver Admin existiert.

- **Raffinerie: Herkunft eines Auftrags.** Ein Auftrag, den eine verbundene App angelegt hat, trägt
  in der Liste und im Detailkopf einen Chip mit dem Namen der App; die Karte „Zugeordnet" zeigt
  „Erstellt von …" und „Zuletzt geändert: …, Zeit" (REQ-REFINERY-027, Migration `V369`).

- **Raffinerie: Status „Abgeholt".** Ein von einer App abgeholter, nicht eingelagerter Auftrag
  heißt „Abgeholt via <App>" und bekommt den Schritt „Abgeholt"; eingelagert bleibt er
  „Eingelagert" (REQ-REFINERY-028).

- **Verbundene Anwendungen: Raffinerieaufträge lesen.** Eine zugelassene Anwendung mit der
  Berechtigung `exchange.refinery.read` liest die eigenen Raffinerieaufträge des Mitglieds über
  `GET /exchange/v1/me/refinery-orders` – laufende und offene als Stand, danach jede Änderung,
  auch Abschluss, Abbruch und Löschung (REQ-XCH-051).

- **Verbundene Anwendungen: Raffinerieaufträge schreiben.** Eine zugelassene Anwendung mit
  `exchange.refinery.write` legt die eigenen Raffinerieaufträge des Mitglieds über
  `POST /exchange/v1/me/refinery-orders/changes` an und ändert Ort, Methode, Laufzeit, Status,
  Kosten und Güter – geprüft gegen die Zähler je Abschnitt, mit Live-Aktualisierung der
  Raffinerie-Seiten und Rückgängig-Machen auf „Verbundene Anwendungen" (REQ-XCH-052, REQ-XCH-056).

- **Audit:** neues Ereignis `REFINERY_ORDER_DELETED`, wenn ein Rückgängig-Machen einen von der
  Anwendung angelegten Auftrag wieder entfernt.

- **Verbundene Anwendungen: Raffinerieaufträge abholen.** Eine Anwendung mit
  `exchange.refinery.write` meldet über die Operation `pickup`, dass ein offener oder laufender
  Auftrag im Spiel abgeholt wurde – auch vor Ablauf der Laufzeit. Der Auftrag wird abgeschlossen und
  erscheint live als „Abgeholt via <Anwendung>"; eingelagert wird nichts, und das Rückgängig-Machen
  öffnet ihn wieder (REQ-XCH-053, REQ-XCH-056).

- **Verbundene Anwendungen: Raffinerieaufträge stornieren und löschen.** Eine Anwendung mit
  `exchange.refinery.write` storniert einen eigenen Auftrag wie die Web-Oberfläche oder löscht einen
  nicht eingelagerten Auftrag samt Gütern; gebuchter Bestand bleibt. Zu viele Löschungen auf einmal
  muss das Mitglied auf „Verbundene Anwendungen" bestätigen, und ein Rückgängig-Machen stellt einen
  gelöschten Auftrag unter seiner alten ID wieder her (REQ-XCH-055, REQ-XCH-056).

- **Raffinerie:** Löscht eine Anwendung einen Auftrag, dessen Detailseite offen ist, sperrt die
  Seite ihre Formulare und zeigt einen Hinweis mit Link zur Auftragsliste.

- **Audit:** neues Ereignis `REFINERY_ORDER_RESTORED` für einen so wiederhergestellten Auftrag.

- **Verbundene Anwendungen: Ertrag beim Abholen einlagern.** Eine Anwendung mit
  `exchange.refinery.store` kann beim Abholen eines Raffinerieauftrags den Ertrag einlagern – mit
  denselben Angaben wie der Einlager-Dialog im Web, für dich selbst, als Logistiker auch für
  Mitglieder deiner Einheiten und auf einen Auftrag. Eine abgelehnte Zeile lehnt das ganze Abholen
  ab; zwei neue Abfragen liefern die möglichen Empfänger und Aufträge (REQ-XCH-053, REQ-XCH-054).

- **Verbundene Anwendungen: VerseKit darf Raffinerieaufträge abgleichen.**
  `docs/legal/approved-clients.md` führt für VerseKit zusätzlich `exchange.refinery.read`, `.write`
  und `.store` und ein Tageslimit von 2000 Schreibvorgängen; beides wird nach dem Release in der
  Registry freigeschaltet (#3162, #3172).

- **Datenaustausch: Kartellbank lesen.** Verbundene Anwendungen können mit dem neuen Recht
  `exchange.bank.read` die Bankkonten lesen, die das Mitglied im Basetool sehen darf, samt
  Buchungen und Tagesverlauf; ohne Verwahrer und interne Notizen, versteckte, geschlossene und
  unbekannte Konten antworten gleich mit `404` (REQ-BXCH-002).

- **Verbundene Apps: drei Bank-Rechte.** `exchange.bank.read`, `exchange.bank.request` und
  `exchange.bank.queue` stehen auf der Admin-Seite und im Zustimmungsdialog; noch keine Anwendung
  hat sie (REQ-BXCH-001).

- **Datenschutz: Bank in verbundenen Anwendungen.** Die Datenschutzerklärung nennt die Bankdaten,
  ihre Rechtsgrundlagen und die Namensverweigerung (REQ-BXCH-007).

- **Datenaustausch: eigene Buchungsanträge.** Verbundene Anwendungen mit `exchange.bank.read`
  lesen die eigenen Buchungsanträge des Mitglieds, auch die im Basetool gestellten, samt
  Änderungs-Feed; ohne interne Notiz, Bankmitarbeiter, Empfänger und Zweck (REQ-BXCH-003).

- **Datenaustausch: Antragseingang der Bank.** Verbundene Anwendungen können mit dem Recht
  `exchange.bank.queue` die offenen Buchungsanträge lesen, die ein Bankmitarbeiter bestätigen oder
  ein Freigeber freigeben soll, nur lesend und mit Link ins Basetool; ohne Bankrolle, Freigabe oder
  offene Freigabe antwortet der Weg mit `403 NOT_BANK_STAFF` (REQ-BXCH-005).

- **Bank: eigene Seite je Buchungsantrag.** `/bank/requests/{id}` zeigt einen Antrag dem
  Antragsteller, den Bankmitarbeitern des Kontos und seinen Freigebern und führt zur Stelle, an der
  sie ihn bearbeiten; Entscheidungen anderer erscheinen ohne Neuladen (REQ-BANK-068).

- **Datenaustausch: Buchungsanträge stellen, korrigieren und stornieren.** Verbundene
  Anwendungen mit `exchange.bank.request` stellen Einzahlungs-, Auszahlungs- und
  Transferanträge des Mitglieds nach denselben Regeln wie im Basetool, korrigieren und stornieren
  dessen offene Anträge; höchstens 20 offene Anträge je Mitglied (REQ-BXCH-004).

- **Bank: Herkunft eines Antrags.** Ein über eine verbundene Anwendung gestellter Antrag trägt
  in der Bearbeitungsliste, auf seiner Antragsseite und in den fremden Anträgen ein Abzeichen
  mit der Anwendung, etwa „über VerseKit“ (REQ-BANK-067).

- Der Reiter *Rollen* eines Mitglieds aktualisiert sich live, wenn ein anderer Admin dort eine Rolle ändert; der nächste Klick scheitert nicht mehr an einem veralteten Stand.

- Eine Rollenänderung auf der Mitgliederseite aktualisiert die offenen Seiten *Bank-Mitarbeiter* und *Bankverwaltung* live, und eine Änderung unter *Bank-Mitarbeiter* den Reiter *Rollen* des Mitglieds.

- Das Entziehen von KRT Member und das Entziehen der eigenen Admin-Rolle fragen vorher nach und nennen die Folgen (Verbundene Anwendungen und Sitzungen bzw. der eigene Admin-Zugang).

- Verweigert das Basetool eine Rollenänderung, etwa weil der letzte aktive Admin seine Rolle behält, nennt der Reiter *Rollen* den Grund statt einer allgemeinen Fehlermeldung.

### Changed

- **Mein Inventar.** Ein Eintrag hängt jetzt an einem Lagerort statt an einer UEX-Nummer. Die
  Ortsauswahl bietet die aktiven Lagerorte und die Orte, an denen du schon Einträge hast; bestehende
  Einträge bleiben unverändert bearbeitbar, auch wenn ihr Ort nicht mehr verfügbar ist.

- **P4K-Import: Katalog-Version 2 von p4kx.** Der Admin-Import liest nur noch LIVE-Kataloge mit
  schemaVersion 2 als `.json`, `.json.gz` oder `.json.zst` (bis 64.000.000 Byte); andere Dateien
  lehnt er sofort ab. Das alte Format des KRT P4K Readers wird nicht mehr gelesen (REQ-P4K-001…003).

- **P4K-Import: Läufe und Abgleich.** Jedes Anwenden wird mit Build und Patch-Version gespeichert,
  ein älterer Build wird abgelehnt, und der Abgleich erfolgt zuerst über die P4K-GUID; Konflikte
  landen in der Prüfliste statt automatisch zusammengeführt zu werden (REQ-P4K-004…007).

- **P4K-Import: Neue Einträge nur auf Wunsch.** „Neue Einträge anlegen" entfällt; neue Items und
  Schiffe entstehen nur noch über das Häkchen „Neue Items und Schiffe anlegen" und nur für
  spielbare Einträge (REQ-P4K-008…010).

- **Mitgliedsrang frei wählbar.** Admins können jedem Mitglied jeden Rang 1–20 geben, unabhängig von
  Leitungssitz oder Rolle; die Prüfung „Rang passt nicht zur Rolle“ (`RANK_OUTSIDE_ROLE_RANGE`) und
  der Bereichshinweis unter dem Rang entfallen (REQ-ROLE-007, ADR-0348).

- **Katalog: Gegenstände folgen dem P4K.** Ein P4K-Import setzt Name, Hersteller, Typ, Größe, Grad,
  Klasse und Masse eines Gegenstands; das SC Wiki füllt nur noch Lücken, und eine abweichende
  Wiki-Angabe erscheint im Sync-Bericht als „Weicht vom P4K ab" (Migration V346, REQ-P4K-017…019).

- **Grad aus dem Spielarchiv.** Der Buchstabe A–D kommt nur für Kühler, Kraftwerke, Quantenantriebe,
  Radare und Schilde aus dem P4K, sonst weiter aus dem Wiki; unbekannte Grade zählt
  `basetool_catalogue_item_grade_unknown_total`.

- **P4K-Import: Schiffsdaten aus dem Spiel.** Der Import übernimmt für bekannte Schiffe Name,
  Klassenname, Hersteller, Crewgröße, Rolle, Laufbahn, Masse, Hüllenpunkte, Größe, Fahrzeugart und
  die Versicherungswerte; die Fracht nur, wenn alle Frachtgitter lesbar sind. UEX und SC Wiki
  überschreiben diese Werte nicht mehr, Abweichungen stehen im Sync-Bericht (REQ-P4K-031).

- **Schiffstypen eindeutig zuordnen.** Hangar-Import und Exchange ordnen Schiffe zuerst über
  Spiel-GUID und Klassenname zu, dann über UEX-ID, zuletzt über den Namen; ein Name, den mehrere
  Schiffstypen tragen, wird nicht mehr dem erstbesten zugeordnet (REQ-P4K-032, REQ-XCH-012).

- **P4K-Import: Rohstoffe.** Ein Rohstoff wird über seine eigene P4K-GUID erkannt; Name, Dichte,
  Kategorie und das Raffinat kommen aus dem P4K. Ein Rohstoff, den ein Rezept braucht, wird beim
  Import angelegt und ist sofort sichtbar; mehrdeutige Zuordnungen landen in der Prüfliste
  (REQ-P4K-024, REQ-P4K-026).

- **Rohstoffkategorien kommen aus dem Spiel.** Die Kategorien sind die Ressourcengruppen des P4K;
  jedes erkannte Material bekommt seine Gruppe beim Import. Ein Material ohne Gruppe erscheint in
  der Prüfliste, wo ein Admin eine bestehende Gruppe zuordnet. Die bisherigen Kategorien
  verschwinden, sobald kein Material sie mehr nutzt; Admins legen keine Kategorien mehr an
  (REQ-P4K-025).

- **P4K-Import: Hersteller.** Der P4K-Import führt Name, Kürzel und Beschreibung (jetzt auch
  deutsch) eines Herstellers; UEX schreibt die Beschreibung nicht mehr, und Abweichungen von UEX und
  SC Wiki stehen im Sync-Bericht. Ist der P4K-Name schon vergeben, landet der Hersteller in der
  Prüfliste; ein Hersteller entsteht nur für ein im selben Lauf angelegtes Item oder Schiff
  (REQ-P4K-020, REQ-P4K-021).

- **Deutsche Namen.** Hersteller, Items, Schiffe und Materialien zeigen auf deutschen Seiten ihren
  deutschen Namen aus dem P4K-Katalog, sonst den englischen; die Suche läuft weiter über den Namen
  (REQ-P4K-023).

- **Herstellerlogos.** Ship-Data, die Hangars samt Schiffsauswahl und die Lager-Itemansichten
  zeigen das Fan-Kit-Logo eines Herstellers, solange keines hinterlegt ist sein Kürzel
  (REQ-P4K-022).

- **Blueprints: ein Produkt, eine GUID.** Deine Blueprints hängen jetzt an der Spiel-GUID des
  hergestellten Items statt am Namen; der P4K-Import stellt bestehende Einträge, Standard-Blueprints,
  Aliase und Materialbörsen-Angebote automatisch um. Hattest du ein Produkt doppelt, bleibt ein
  Eintrag mit dem frühesten Datum und deiner Notiz (REQ-INV-070, REQ-P4K-029).

- **Blueprint-Import: mehrdeutige Namen.** Steht ein Name im Game.log für mehrere Produkte, schlägt
  der Import alle vor; deine Auswahl wird als Alias gemerkt (REQ-INV-006).

- **Exchange-API: `guid` für Blueprints.** Blueprint-Referenzen tragen `guid`; `bt` ist für
  Blueprints veraltet und bleibt 90 Tage nutzbar (REQ-XCH-015).

- **Neue Lagerorte nur noch auf der Sternenkarte.** Ein Lagerort ohne Stadt oder Station entsteht
  nur noch auf einem sichtbaren Objekt der Sternenkarte (REQ-P4K-036).

- **Aufträge.** Wer einen Auftrag einsehen darf, sieht Besitzer und Standort des verknüpften Bestands im Item-Bestand, in der Item- und Materialsammlung und in den Lager-Auswahlen; außerhalb der bearbeitenden Einheit stand dort bisher nur „—".

- **P4K-Import: Blaupausen.** Rezept, Mengen samt Mengenfaktor, Wahlplätze, Mindestqualität,
  Herstellzeit, Werte-Modifikatoren, Kategorie, Standard-Freischaltung und Zerlegen kommen aus dem
  P4K; das SC Wiki füllt nur noch Lücken und meldet abweichende Werte im Sync-Bericht. Mit dem
  Häkchen „neue Items und Schiffe anlegen“ legt der Import auch Blaupausen an, deren Item es gibt
  (REQ-P4K-027, REQ-P4K-028).

- **Prüfliste: Rohstoff zuordnen.** Eine Rezept-Ressource ohne eindeutigen Rohstoff bekommt in der
  Prüfliste einen Rohstoff zugeordnet; die Zuordnung bleibt bei jedem weiteren Import erhalten
  (REQ-P4K-024).

- **Herstellbarkeit mit Wahlplätzen.** Muss man nur zwei von drei Plätzen füllen, zählt die
  Herstellbarkeit die zwei Plätze, die das eigene Lager am besten abdeckt; additive Werte stehen im
  Rezept als „+1“ statt als Prozentfaktor (REQ-INV-048, REQ-INV-069).

- **Bauplan-Werte aus dem P4K-Katalog.** Die Grundwerte der Rezeptansicht (z. B. Schildstärke,
  Schadensminderung, Temperaturen) kommen jetzt aus dem P4K-Katalog; das SC Wiki füllt nur noch
  Lücken, und der Tooltip nennt die Quelle („P4K" oder „SC Wiki"). Weicht ein Wiki-Wert um mehr als
  1 % ab, steht das im Sync-Bericht (REQ-P4K-030).

- **Einsatzseite auf dem Smartphone mit mehr Platz.** Titel, Buttons und Eckdaten scrollen mit weg,
  nur die Tabs bleiben oben; darüber erscheint eine schmale Leiste mit Name, Status und „Anmelden“.
  Die Eckdaten stehen in einer Zeile, die Tabs tragen kurze Namen (REQ-MISSION-033).

- **VerseKit statt SC Extractor.** Der Basetool SC Extractor wird nicht mehr weiterentwickelt. Die
  Links neben dem Import auf der Blueprints-Seite und beim Anlegen eines Raffinerieauftrags führen
  jetzt zu VerseKit, das seine Funktionen anbietet und mit dem Basetool synchronisiert; der
  Extractor-Eintrag auf der Seite „Star-Citizen-Links" entfällt.

- **Bank: Bestätigung über Limit.** Liegt keine Freigabe in der App vor, muss die Notiz
  Bankmitarbeiter beim Bestätigen nennen, wer freigegeben hat („Wer hat freigegeben?“). Ohne diese
  Angabe wird die Buchung abgelehnt.

- **Bank: „Freigabe nötig" für die zuständige Freigabe.** Ein Antrag über dem Limit meldet nur noch
  denen „Freigabe nötig", deren Freigabe er braucht – Kontoverantwortliche, Bankleitung im mittleren
  KRT-Band, OL über T2 – statt ihnen „Neuer Buchungsantrag" zu schicken. Die Meldung verschwindet mit
  Freigabe, Ablehnung, Rückzug oder Bestätigung (REQ-NOTIF-033).

- **Bank: Weniger Meldungen für die OL.** Anträge auf das KRT-Konto melden der OL keinen neuen Antrag
  mehr, nur noch „Freigabe nötig" über T2 (REQ-NOTIF-033).

- **Raffinerie: Spieldaten und Finanzen getrennt gesperrt.** Ein Raffinerieauftrag hat jetzt je
  einen Versionszähler für Spieldaten (Ort, Methode, Zeit, Status, Materialien) und Finanzen; wer
  gleichzeitig die Zeit und die Kosten desselben Auftrags bearbeitet, speichert beides ohne
  Konflikt, und das Formular schreibt nur die geänderten Teile (REQ-REFINERY-029).

- **Rollen kommen nur noch aus dem Basetool.** Backend und Oberfläche lesen Admin, KRT Member, Bank Employee und Bank Management ausschließlich aus der Basetool-Datenbank; Login und täglicher Keycloak-Abgleich schreiben keine Rollen mehr. Eine Rollenänderung wirkt im Backend sofort, in der Oberfläche spätestens nach einer Minute.

- **Freigabe einer Registrierung vergibt KRT Member.** Neue Konten erhalten die Rolle nicht mehr automatisch aus Keycloak.

- **Keycloak-Realm ohne Anwendungsrollen.** Der Provisioner löscht die vier Realm-Rollen und nimmt der Web-Anmeldung den Rollen-Claim; `scripts/restore-keycloak-realm-roles.py` stellt sie für einen Rollback aus der Datenbank wieder her. `APP_SECURITY_PARTIAL_ROLE_SCOPE_CLIENT_IDS` entfällt.

- **Bankhalter folgen Rollenänderungen sofort.** Wer im Basetool die Rolle Bank-Mitarbeiter oder
  Bank-Management erhält oder verliert, wird gleich danach als Halter angelegt, reaktiviert oder
  deaktiviert, nicht erst beim nächsten nächtlichen Abgleich.

- **Grafana-Zugang über eine eigene Keycloak-Rolle.** Grafana lässt nur noch Konten mit der
  Client-Rolle `grafana-admin` am Keycloak-Client `grafana` herein; die Basetool-Rolle Admin genügt
  dafür nicht mehr.

- **Zugelassene Anwendungen: Bank-Rechte für VerseKit.** VerseKit ist für `exchange.bank.read`,
  `exchange.bank.request` und `exchange.bank.queue` zugelassen, unter der Bedingung, fremde
  Bankdaten nur im Speicher und höchstens 7 Tage zu halten. Freigeschaltet werden die Rechte erst
  mit der VerseKit-Version, die sie nutzt; bis dahin bleibt der Bank-Schalter aus.

- **Menü „Staffel": „Org-Einheits-Bank" heißt jetzt „Meine Einheit".** Der Eintrag öffnet die Reiter
  „Bank" (bisher „Staffel-Bank") und „Leitung"; die Bankseite heißt „Bank meiner Einheit". Adresse,
  Favoriten und Startseite bleiben unverändert.

- **Raffinerie-API: `parts` ist Pflicht.** `PUT /api/v1/refinery-orders/{id}` verlangt die zu
  schreibenden Teile und deren Abschnittszähler; das Ersetzen des ganzen Auftrags und das Feld
  `version` entfallen (REQ-REFINERY-029).

### Fixed

- **Katalog-Abgleich.** Varianten bleiben getrennt; unvollständige Antworten und fehlgeschlagene Einzelzeilen lösen keine irrtümlichen Löschmarkierungen aus. Doppelte Artikel werden mit Archiv und Weiterleitungen zusammengeführt; Bestände und bestehende Verweise bleiben erhalten.

- **Schiffsdaten.** Das Wiki-Inneninventar wird mit der richtigen SCU-Einheit übernommen; alle Wiki-Abfragen eines Laufs nutzen denselben Spielstand.

- **Freigabe wirkt sofort.** Ein frisch freigegebenes Mitglied, das während der Wartezeit
  angemeldet war, sah nach dem Login „Dashboard konnte nicht geladen werden“ statt der
  Nutzungsbedingungen, bis es einige Minuten später neu lud. Das Backend speichert den Status
  „wartet auf Freigabe“ nicht mehr im Berechtigungs-Cache zwischen (REQ-SEC-056).

- Auftragsdetails: Die aufgeklappten Lagereinträge eines Materials zeigen die Mengeneinheit übersetzt („Stück" statt „PIECE") und Stückzahlen ohne Nachkommastellen.

- **Keycloak.** Die Realm-Provisionierung ergänzt den erforderlichen Admin-API-Scope für Keycloak 26.8.2, damit Benutzersynchronisation und das Trennen verbundener Anwendungen funktionieren.

- **Katalog-Abgleich: P4K-Identität bleibt erhalten.** Die automatische Zusammenführung doppelter
  Wiki-/UEX-Items führt zwei Items mit verschiedenen P4K-GUIDs nicht mehr zusammen, sondern legt sie
  der P4K-Prüfliste vor; eine P4K-GUID des aufgelösten Eintrags wandert auf den verbleibenden, und
  dessen P4K-Name wird nicht mehr vom UEX-Namen überschrieben (REQ-P4K-007).

- **P4K-Import: Anwenden wartet auf laufende Wiki-/UEX-Syncs.** Ein P4K-Anwenden läuft nie mehr
  gleichzeitig mit einem Wiki- oder UEX-Sync; hält ein Sync die Sperre zu lange, schlägt der Job mit
  einer Meldung fehl und ändert nichts (REQ-P4K-004).

- **Aufträge.** Im Tab *Items* sehen alle Betrachter eines Auftrags die Zeile „Bedarf je Stück", nicht nur Bearbeiter mit Logistiker-Rechten.

- **Exchange-API: Items nicht mehr fälschlich mehrdeutig.** Ein Item wie `CoverAll` oder `Mirage`
  wird in Lager- und Org-Lager-Änderungen nicht mehr als `AMBIGUOUS` abgelehnt, nur weil ein
  Materialname ähnlich klingt; ein exakter Item-Treffer geht jedem unscharfen Materialvorschlag vor.

- **Exchange: regelmäßiger Sync füllt das Speicherbudget nicht mehr.** Ein Mitglied, dessen
  Anwendung alle 5 Minuten Lager und Schiffe abgleicht, bekam Schreibvorgänge mit
  `503 EXCHANGE_BUDGET_EXHAUSTED` abgewiesen. Das Gateway hält Idempotency-Antworten jetzt 1 Stunde
  statt 24 und hat größere Budgets (4 MiB pro Mitglied, 64 MiB pro Anwendung, 128 MiB gesamt);
  `Retry-After` einer Budget-Abweisung nennt die echte Wartezeit statt höchstens einer Stunde
  (REQ-XCH-020, REQ-XCH-023, ADR-0221).

- **Richtige Item-Namen im Katalog.** Der UEX-Abgleich überschreibt den Namen eines Items nicht
  mehr, wenn P4K-Import oder SC Wiki es kennen; UEX führt manche Items doppelt unter einer UUID mit
  falschem Namen. So heißt etwa die Behring-S6-Gatling wieder „AD6B Ballistic Gatling“ statt
  „Breakneck S4 Gatling“, und die Namenssuche der Schnittstelle findet sie (REQ-P4K-017).

- Dashboard: „Anpassen“ ist jetzt ein dezenter Button in der Datumszeile des Seitenkopfs und liegt auf dem Handy nicht mehr auf dem ersten Widget.

- **Teilnehmerzeilen auf dem Handy vollständig lesbar.** Im Reiter „Teilnehmer & Einheiten“
  wurden Name, Staffel-Kürzel und Wunschfunktion von Funktionsauswahl und Buttons abgeschnitten
  oder überdeckt. Auswahl und Buttons rutschen bei wenig Platz jetzt in eine zweite Zeile
  (REQ-MISSION-005).

- Materialbörse: on a phone or tablet (including the PWA) the Angebote and Gesuche boards open on the list again; an entry's detail opens only when it is tapped, and „Liste" stays on the list after a refresh.

- **Materialtabellen eines Auftrags auf dem Handy lesbar.** *Bedarf* und *Materialien* zeigen jedes
  Material als Karte mit einer Zeile pro Wert – Beschriftung links, Zahl rechts – statt eines
  verrutschten Fließtexts, in dem Zahl und Bezeichnung nicht mehr zusammenpassten.

- **Staffel bearbeiten nach Bereichszuordnung.** Wurde eine Staffel einem Bereich zugeordnet, meldete
  das Speichern unter Admin → Staffeln fälschlich „Konflikt: Jemand war schneller“, weil die
  Staffelliste aus dem Cache eine veraltete Version lieferte. Die Zuordnung leert den Cache jetzt.

- **Raffinerie einlagern: nur Ergebnisse des Auftrags.** Beim Einlagern eines Raffinerieauftrags
  wird eine Position abgelehnt (400), deren Material kein Ergebnis des Auftrags ist; es wird dann
  nichts eingelagert (REQ-REFINERY-022).

- Aufträge: Die staffelübergreifenden E2E-Abläufe „A bestellt, B liefert" verknüpfen den Bestand von Staffel B wieder über ein Mitglied beider Staffeln, wie es die Tenancy-Regel der Lager-Zuordnung (REQ-ORDERS-018) verlangt; die Regel selbst bleibt unverändert.

- **Verbundene Anwendungen: Aktivitäten an Raffinerieaufträgen** stehen im Verlauf als lesbarer
  Text statt als interner Code.

- **Verbundene Anwendungen: Rückgängig bei Raffinerieaufträgen** stellt einen Auftrag, den eine
  Anwendung in einem Rutsch geändert und gelöscht hat, zuverlässig wieder her, mit seinem
  Schlüssel, und überschreibt keine Änderung mehr, die du zwischendurch im Basetool gemacht hast.

- Ein Auftrag an einer Station ohne Raffinerie lässt das Rückgängigmachen nicht mehr scheitern, und
  ein wiederhergestellter Lauf meldet sich erneut, wenn er fertig ist.

- **Bank: zweckgebundene Anträge behalten Betrag und Empfänger.** Eine Korrektur eines Ankauf-Antrags
  darf Betrag, Zielkonto und Empfänger nicht mehr ändern, weder im Web noch über den Austausch;
  Notiz und Begründung bleiben änderbar (REQ-BANK-056, REQ-BANK-061).

- **Bank: korrigierte Einzahlungen brauchen keine Freigabe mehr.** Eine Korrektur wird jetzt genau
  wie die Antragstellung eingestuft: Einzahlungen bleiben freigabefrei, zweckgebundene KRT-Abrufe
  behalten ihre Freigabestufe (REQ-BANK-042, REQ-BANK-056).

- **Raffinerie: Speichern, Abbrechen und Einlagern ohne falschen Konflikt.** Schreibt eine
  verbundene Anwendung oder ein zweiter Tab gleichzeitig einen anderen Abschnitt des Auftrags,
  scheitert die Aktion im Web nicht mehr mit einem Konflikt (REQ-REFINERY-029).

- **Raffinerie: Speichern ohne JavaScript speichert wieder.** Ein Absenden des Auftragsformulars,
  das das Seitenskript nicht abfängt, schreibt alle Abschnitte statt nichts (REQ-FE-006).

- **Raffinerie: Waren behalten ihre ID.** Eine Änderung von Zeit, Status oder Waren im Web ändert
  die vorhandenen Waren an Ort und Stelle, statt sie neu anzulegen; die IDs, die eine verbundene
  Anwendung hält, bleiben gültig (REQ-REFINERY-029).

- **Raffinerie: Gelöscht-Hinweis nur nach Rückfrage.** Die Detailseite sperrt sich erst, wenn der
  Server bestätigt, dass der Auftrag weg ist; ein Verbindungsabbruch, ein geöffneter Dialog oder ein
  fremdes Browser-Signal sperrt sie nicht mehr, und nach einem Rückgängig wird auch das
  Einlagern-Formular wieder frei (REQ-XCH-055).

- **Raffinerie: „via <Anwendung>" nur bei abgeschlossenen Aufträgen.** Ein wieder geöffneter oder
  abgebrochener Auftrag zeigt den Hinweis auf die abholende Anwendung nicht mehr
  (REQ-REFINERY-028).

- **Bank: Freigaben gelten nur für den gelesenen Stand.** „Freigabe erteilen" schickt den Stand des
  Antrags mit; wurde er inzwischen korrigiert, lehnt die Bank die Freigabe mit einem Konflikt ab,
  statt einen geänderten Betrag freizugeben (REQ-BANK-056).

- **Bank: „Antrag nicht gefunden" erscheint wieder.** Ein unbekannter oder nicht sichtbarer Antrag
  zeigt auf `/bank/requests/{id}` den leeren Zustand statt der Fehlerseite, auch beim
  Live-Aktualisieren (REQ-BANK-068).

- Exchange refinery orders: a change set naming one material twice in different ways no longer fails with a server error, and a create returns its new goods ids in the order of its goods.

- Exchange refinery orders: several store lines on one good book their sum into the good's yield, and a dry run decides later ops on those yields as the real run does.

- Exchange refinery orders: confirming a held change set re-checks the store capability and decides job orders as the client's own request would, not under the browser session's role or pin.

- Exchange refinery orders: a create needs at least one good and the last good cannot be removed (`GOODS_REQUIRED`); store lines on a completed order are `ORDER_STORED`.

- Exchange refinery orders: concurrent creates under one key no longer duplicate an order, a set never locks another member's order, a resent cancel is `unchanged`, deletes that remove nothing no longer trip the mass-change guard, and fields an op does not use are ignored.

### Security

- **Exchange: Spieltexte bleiben im Basetool.** Beschreibungen aus Wiki, UEX und P4K sind als Spieltext markiert und erreichen keinen externen Client: ein Architekturtest verbietet dem Exchange, sie zu lesen, jedes veröffentlichte Feld ist klassifiziert, und das Gateway weist eine Backend-Antwort mit einem nicht deklarierten Feld mit `502` ab. Solche Antworten zählt `answer_contract_broken`, `ExchangeAnswerContractBroken` meldet sie (REQ-XCH-050, REQ-P4K-033, ADR-0344).

- **Org-Bank: verborgene Konten wie unbekannte.** Ein Konto, das der Aufrufer nicht sehen darf,
  antwortet auf allen Konto-Routen der Org-Bank mit demselben 404 wie eine unbekannte Konto-ID;
  Konto-IDs lassen sich so nicht mehr erraten (REQ-BANK-066).

- **Raffinerie einlagern: nur sichtbare Aufträge.** Beim Einlagern eines Raffinerieauftrags lässt sich
  eine Position nur noch einem Auftrag zuordnen, den man in der eigenen Einheit sieht; ein Auftrag
  einer fremden Einheit wird wie ein unbekannter abgelehnt (404) (REQ-REFINERY-022).

- **Lager.** Beim Einbuchen und beim Zuordnen lässt sich Lagerbestand nur noch Aufträgen
  zuordnen, die du in deiner Einheit siehst; ein Auftrag einer fremden Einheit wird wie ein
  unbekannter abgewiesen.

- **Weniger Rechte für das Admin-API-Konto des Backends.** Der Realm-Provisioner entzieht dem
  Dienstkonto von `backend-service` die nicht mehr benötigte Keycloak-Rolle `view-realm`.

- **Bank: Leitungssitze ohne KRT Member geben keine Kontorechte mehr.** Wer seine KRT-Member-Rolle
  verliert, aber den Sitz behält, ist nicht mehr Kontoverantwortliche/r, ist nicht mehr von der
  Freigabe befreit und darf nichts mehr freigeben oder einstellen — im Web und über den Austausch
  (REQ-SEC-015, REQ-BANK-034).

## [v1.22.3](https://github.com/krt-profit/basetool/releases/tag/v1.22.3) - 2026-11-05

### Fixed

- Einsatzdaten verwalten: Eine Aufgabe ohne angehakte „Führungsposition" lässt sich wieder bearbeiten
  und umbenennen, statt mit „Aktion fehlgeschlagen" abzubrechen (Backend `PUT /api/v1/job-types/{id}`).

### Security

- **Keycloak auf 26.8.2 angehoben (Sicherheitsupdate).** Das Patch-Release schließt 33
  Sicherheitslücken, darunter mehrere Kontoübernahmen beim Login und beim Verknüpfen von
  Identitäten sowie eine gespeicherte XSS-Lücke auf der Login-Seite.

## [v1.22.2](https://github.com/krt-profit/basetool/releases/tag/v1.22.2) - 2026-11-05

### Added

- **Star-Citizen-Links: Tallyline.** Der Bereich „Organisation" verlinkt Tallyline, den Desktop-Client für DataRunner, der Terminal-Daten an UEX meldet (REQ-UI-025).

- **Exchange: Hangar-Exporter zugelassen.** Die Browser-Erweiterung Hangar-Exporter (Chrome, Edge, Firefox) darf die eigenen Schiffe eines Mitglieds lesen und abgleichen (`exchange.hangar.read`/`write`); eine Loopback-Berechtigung für eine lokale Begleit-App ist für Erweiterungen jetzt zulässig (ADR-0334, REQ-XCH-027).

### Changed

- **Star-Citizen-Links: Desktop-Werkzeuge unter „Organisation".** VerseKit steht jetzt im Bereich „Organisation" statt unter „Datenbanken & Crafting", und der Basetool SC Extractor ist dort neu verlinkt (REQ-UI-025).

- **Exchange-Gateway: `Date` lesbar für Erweiterungen.** Das Gateway gibt `Date` per CORS frei, damit eine Erweiterung ihren Uhrversatz für DPoP messen kann.

### Fixed

- **Überwachung: weniger Fehlalarme bei Token-Anfragen je Exchange-Client.** `ExchangeClientTokenRequestSurge` misst die Token-Anfragen eines Clients jetzt zusätzlich an seinem Gateway-Verkehr und meldet nur noch, wenn mindestens 30 davon in der Stunde nicht durch diesen Verkehr erklärt sind. Ein voller Abend oder mehr Mitglieder, die den Client nutzen, lösen den Alarm damit nicht mehr aus; eine Anmeldeschleife ohne API-Aufrufe und über Browser gesteuerte Anmeldungen weiterhin (REQ-XCH-028, ADR-0303).

- **Überwachung: neue Verbindungen wachsen mit dem Client.** `ExchangeClientDeviceLoginSurge` und `ExchangeInstallationSurge` vergleichen eine Stunde jetzt mit der stärksten Stunde des Clients in den sieben Tagen vor dem letzten Tag, nicht mehr mit dem Wochenschnitt oder einem festen Wert. Abendspitzen und eine wachsende Nutzerschaft lösen sie nicht mehr aus; eine Welle weit über alles, was der Client in der Woche hatte, weiterhin (REQ-XCH-007, REQ-XCH-028, ADR-0303).

## [v1.22.1](https://github.com/krt-profit/basetool/releases/tag/v1.22.1) - 2026-11-03

### Added

- **Raffinerie.** Der Tooltip des Ertragsbonus-Badges im Auftragsformular zeigt jetzt auch den
  UEX-Durchschnitt der letzten 7 und 30 Tage. Der UEX-Sync speichert dafür zwei neue Werte je
  Raffinerie und Material (Migration V336).

- **Materialdetails.** Die Terminal-Tabelle zeigt unter Verkaufs- und Einkaufspreis den
  UEX-Durchschnittspreis, als Tooltip die durchschnittlichen SCU-Mengen und in der neuen Spalte
  „Container (SCU)“ die Containergrößen, die das Terminal für die Ware annimmt.

- **UEX-Daten (Admin).** Die Terminal-Tabellen zeigen die größte Containergröße, die Dienste vor
  Ort (Raffinerie, Tanken, Reparatur) und die Spielversion, auf der die UEX-Daten des Terminals
  beruhen.

- **Materialien.** Der UEX-Abgleich speichert jetzt, wo ein Material vorkommt (Sternensystem,
  Planet, Mond, Orbit, POI), und liefert die Fundorte über `GET /api/v1/materials/{id}/occurrences`
  aus. Angezeigt werden sie noch nicht.

### Changed

- **Schmalere Fußleiste.** Der Fan-Site-Hinweis von CIG steht nicht mehr in der Fußleiste und im
  Handy-Menü, sondern nur noch auf der Startseite; die Fußleiste ist damit wieder einzeilig
  (REQ-UI-018, ADR-0332).

- Dashboard: Im Dialog „Widget hinzufügen" steht jedes Widget jetzt als eigene abgesetzte Karte mit fettem Titel und gedämpfter Beschreibung, damit die Einträge klar voneinander zu unterscheiden sind.

- **UEX-Sync.** Die UEX-API wird unter ihrer neuen Adresse `api.uexcorp.uk` abgefragt.

### Fixed

- **Kartellbank.** Die Kennzahlen-Karten im Dashboard haben wieder Abstand zur Tab-Leiste, wie auf
  den übrigen Seiten.

- Startseite: Im Anpassen-Modus ragen die Bedienknöpfe schmaler Widgets nicht mehr aus ihrer Box heraus; sie brechen bei Platzmangel in eine eigene Zeile um.

- **Navigation (Leiste).** Das Konto-Menü ist breit genug für die Umschaltung Schublade / Leiste /
  Angeheftet; sie lässt sich ohne seitliches Scrollen bedienen.

- Dialog forms (e.g. Mindestbestand) show each label above a full-width field instead of ragged inline label/field pairs; the Mindestbestand dialog uses the wide dialog size.

- Dashboard: the widget headings no longer cover the opened navigation-rail menu, and they no longer stick or take the page header's bar styling; the page-header rules now apply only to the page header.

- Kopfleiste: Bleibt jetzt auch auf der Missionsseite beim Scrollen oben stehen, wie auf allen anderen Seiten; der Missionskopf rastet direkt darunter ein.

- **Schiffsdaten.** Kleine Fahrzeuge mit weniger als 1 SCU Laderaum (z. B. ATLS GEO mit 0,8 SCU) werden nicht mehr auf 0 SCU abgerundet und erscheinen jetzt in der Profitrechnung.

- **UEX-Sync.** Vergibt UEX die ID eines Gegenstands neu, bleibt der Gegenstand über seine UUID mit dem richtigen Eintrag verbunden, statt die Daten eines anderen Gegenstands zu übernehmen.

### Security

- **Abhängigkeiten.** OpenTelemetry auf 1.67.0 angehoben (CPU-Last durch manipulierte
  `tracestate`-Header, CVE-2026-118259) und Guava im Build auf 33.7.2 festgelegt
  (GHSA-xxph-c9ww-hj94).

## [v1.22.0](https://github.com/krt-profit/basetool/releases/tag/v1.22.0) - 2026-11-02

### Added

- **Einsätze: Alle ein- und auschecken.** Einsatz-Manager sehen auf dem Crew-Board eines laufenden Einsatzes „Alle einchecken“ und „Alle auschecken“; bereits gesetzte Ankunfts- und Endzeiten bleiben unverändert.

### Changed

- **Schnellzugriff: Ankauf- und Spenden-Tabs sofort da.** „Eingehende Spenden“, „Statistik“, „Partner“, „Handelsbeauftragte“ und „Bericht“ stehen im Schnellzugriff (`Strg`/`⌘` + `K`) ab dem ersten Tastendruck, statt nach dem ersten Öffnen nachgeladen zu werden.

### Removed

- **Beförderungssystem.** Die Seiten des Beförderungssystems (Übersicht, meine Bewertungen,
  Verwaltung, Themen und Rangvoraussetzungen), ihre Menüeinträge, der Bereich „Beförderung“ im
  Audit-Log und der Schalter pro Staffel entfallen.

- **Bewertungen werden gelöscht.** Beim Update werden alle gespeicherten Bewertungen, Themen,
  Rangvoraussetzungen und Beförderungs-Audit-Einträge ohne Export entfernt.

- **Organigramm.** Die Seite `/org-chart` samt Editor ist entfernt; Führungsränge vergibst du wie bisher auf der Seite „Leitung“. Im Menü *Staffel* steht jetzt die Org-Einheits-Bank, „Leitung“ ist ihr Reiter.

- **Schnellzugriff.** Die Suche nach Org-Einheiten und Mitgliedern (Präfixe `@`, `mitglied:`, `einheit:`) entfällt, weil sie auf das Organigramm führte.

- **Grand Admiral ohne Account.** Den Freitext-Grand-Admiral gibt es nicht mehr; Grand Admiral wird nur ein OL-Mitglied mit Account (Seite „Leitung“). Backend: `GET /api/v1/leadership` ersetzt `GET /api/v1/org-chart/leadership`.

### Fixed

- **Navigation: Ankauf- und Spenden-Tabs nur mit Berechtigung.** „Eingehende Spenden“, „Statistik“, „Partner“, „Handelsbeauftragte“ und „Bericht“ werden als Favorit, Tab-Leisten-Platz und Startseite nur noch angeboten, wenn du die Seite öffnen darfst; ein gespeicherter Eintrag ohne Berechtigung wird entfernt.

## [v1.21.0](https://github.com/krt-profit/basetool/releases/tag/v1.21.0) - 2026-11-02

### Added

- **Kartellbank (API).** Neuer Lesezugriff `GET /api/v1/bank/org-units/accounts/visible` liefert
  seitenweise alle Einheitenkonten, die du auf der Einheiten-Bankseite sehen darfst, mit Saldo,
  Sparziel und 30-Tage-Verlauf – KRT-Konto zuerst, dann die Konten deines aktiven Kontexts. Grundlage
  für das kommende „Bank“-Widget der Startseite.

- **Schnellzugriff findet Missionen, Operationen und Material.** Ab zwei Zeichen zeigt `Strg K`
  neben den Seiten auch passende Missionen, Operationen und Materialien – nur die, die du auf der
  jeweiligen Seite auch sehen darfst. Präfixe wie `>` (Aktionen), `/` (Seiten) oder `mission:`
  grenzen die Suche ein, `?` zeigt alle Präfixe.

- **Aufträge: externe Bearbeiter.** Ein Logistiker des Auftrags kann jedes aktive Konto als
  Bearbeiter eintragen; die Auswahl zeigt die Mitglieder der bearbeitenden Einheit zuerst und
  markiert alle anderen mit ihrer Einheit. Der Eintrag öffnet dem Bearbeiter diesen einen Auftrag
  vollständig, auch außerhalb seiner Einheit; er darf nur seine eigene Notiz pflegen und sich
  selbst austragen. Das Ein- und Austragen externer Bearbeiter wird im Aktivitätsprotokoll eigens
  erfasst.

- **Lager: Mindestbestände.** Logistiker und Leitung einer Einheit legen im neuen Tab
  „Mindestbestände“ für ein Material und eine Qualitätsstufe einen Mindest- und einen Zielbestand
  fest. Der Tab zeigt, wie viel freier Bestand der Einheit jedem Mindestbestand zugeteilt ist –
  höchste Stufe zuerst, ohne persönliche, gestohlene oder reservierte Mengen – und markiert zu
  niedrige Bestände; Änderungen erscheinen bei allen ohne Neuladen.

- **Lager: Mindestbestände für Gegenstände.** Neben Materialien lassen sich jetzt auch Items mit
  einem Mindest- und Zielbestand überwachen (nur ganze Stück, ohne Qualitätsstufe). Jede Zeile zeigt
  zusätzlich, wie viel die Einheit bereits angefordert hat – offene Bedarfe und offene oder laufende
  Aufträge ab der Qualitätsstufe der Zeile; die Menge zählt nie als Bestand.

- **Lager: niedrige Bestände.** Ein Material mit unterschrittenem Mindestbestand trägt im globalen
  Lager die Markierung „Niedrig“. In der Zeile des Mindestbestands legen Logistiker per „Auftrag
  anlegen“ und „Bedarf anlegen“ einen Auftrag oder Bedarf mit Material, Stufe und Fehlmenge
  vorausgefüllt an.

- **Aufträge: „Ich bearbeite".** Die Auftragsübersicht hat ein viertes Segment (Meine · Ich bearbeite ·
  Zu bearbeiten · Alle) mit allen Aufträgen, in denen du als Bearbeiter eingetragen bist. Wer als
  Bearbeiter eingetragen ist, aber keinen Zugriff auf die Auftragsbearbeitung hat, sieht „Aufträge"
  in der Navigation und darin nur dieses Segment.

- **Mindestbestand unterschritten.** Fällt ein Mindestbestand unter sein Minimum, erhalten die direkten Logistiker und Leitungsposten der Einheit genau eine Benachrichtigung; erst wenn der Zielbestand wieder erreicht ist, meldet er sich erneut. Die Meldung lässt sich im Profil unter Lager abschalten.

- **Niedrig-Markierung und Kurzbefehle für Items.** Auch Items mit unterschrittenem Mindestbestand tragen im globalen Lager die Markierung „Niedrig“, und „Auftrag anlegen“ / „Bedarf anlegen“ öffnen sich mit dem Item vorbelegt.

- **Schnellzugriff findet Blueprints, Schiffe, Org-Einheiten, Aufträge und Mitglieder.** `Strg K`
  zeigt jetzt auch Blueprints, Schiffstypen der Einheit, Org-Einheiten und Mitglieder aus dem
  Organigramm sowie Aufträge nach Nummer (`#12`, ab einer Ziffer) – nur, was du auf der jeweiligen
  Seite auch sehen darfst. Das Organigramm hebt die gefundene Einheit oder Person hervor.

- **Navigation.** Mit dem Stern im Seitenkopf legst du eine Seite oder einen Reiter als Favorit ab
  (bis zu 12). Ganz oben im Menü steht dann die Gruppe „Favoriten“, auf jedem Gerät gleich; ein
  Favorit, den der aktive Bereich nicht anbietet, erscheint ausgegraut mit „In … nicht verfügbar“.
  Ändert sich dieselbe Liste in einem anderen Fenster, lädt nur die Favoritenliste neu und weist
  darauf hin.

- **Datenschutz.** Deine Favoriten sind Teil des Datenexports (Abschnitt „Navigationseinstellungen“)
  und werden beim Zusammenführen zweier Konten vereinigt.

- **Navigation.** Auf großen Bildschirmen wählst du unter „Darstellung“ (Profil und Seitenleiste): die Schublade wie bisher, eine Leiste mit einem Symbol je Gruppe und aufklappbaren Untermenüs (ab 1025 px) oder eine angeheftete Seitenleiste (ab 1280 px). Die Wahl wird für alle Geräte gespeichert; auf schmaleren Bildschirmen gilt weiter die Schublade.

- **Navigation.** Unter „Anpassen“ im Menü blendest du Seiten aus: Sie wandern in den eingeklappten
  Bereich „Mehr“ und fehlen im Schnellzugriff (Strg+K), samt ihren Reitern. Jeder Eintrag hat dort
  einen Stern und ein Auge, 44 Pixel groß bis 1024 Pixel Breite; Persönliches lässt sich nur
  favorisieren. Ein Favorit und eine ausgeblendete Seite schließen sich aus. „Alle wieder
  einblenden“ und „Alle Favoriten entfernen“ setzen zurück. Das Ausblenden gilt auch im
  Admin-Modus.

- **Datenschutz.** Deine ausgeblendeten Seiten sind Teil des Datenexports und werden beim
  Zusammenführen zweier Konten vereinigt, ohne die Favoriten.

- **Dashboard.** Die Startseite ist jetzt ein Dashboard aus Widgets in zwei Spalten: Nächste Tage und Information links, Favoriten und Benachrichtigungen rechts. Über „Anpassen“ ordnest du die Widgets, wechselst die Spalte, entfernst sie, fügst sie hinzu (höchstens 12), stellst ihre Optionen ein oder stellst den Standard wieder her.

- **Information.** Administratoren bearbeiten die Information direkt im Dashboard.

- **Schnellzugriff mit „Häufig“, Favoriten und Tastenkürzeln.** `Strg K` zeigt ohne Eingabe
  Favoriten, häufig besuchte Seiten und zuletzt besuchte Seiten, jede Seite nur einmal; getippte
  Treffer werden nach deiner Nutzung geordnet. Neue Aktionen setzen die aktuelle Seite als Favorit,
  blenden sie aus oder öffnen „Anpassen“. `Strg Enter` öffnet einen Treffer in einem neuen Tab,
  `Tab` übernimmt einen Präfix-Vorschlag und `Strg D` setzt die markierte Seite als Favorit.

- **Navigation.** Die Tab-Leiste am Handy hat drei frei wählbare Plätze, dazu fest „Meldungen“ und
  „Menü“. Bis zur ersten Änderung füllen deine Favoriten sie, dann Missionen, Lager und Aufträge;
  die erste Änderung legt alle drei Plätze fest. Unter „Anpassen“ wählst du pro Platz eine Seite
  oder tauschst Nachbarn, ein langer Druck auf einen Tab öffnet dieselbe Auswahl. Eine bereits
  belegte Seite tauscht die Plätze; ist ein Platz hier nicht verfügbar, springt der nächste Favorit
  oder Standard ein. „Tab-Leiste zurücksetzen“ macht sie wieder automatisch. Im Admin-Modus gibt es
  eine eigene Leiste (Admin-Dashboard, Mitgliederverwaltung, Audit-Logs).

- **Datenschutz.** Deine Tab-Leisten sind Teil des Datenexports.

- **Navigation.** Unter „Anpassen“ verschiebst du Gruppen und Links im Menü mit Pfeil-Buttons oder
  Alt+Pfeil hoch/runter; der Fokus bleibt auf dem verschobenen Eintrag und eine Ansage nennt die
  neue Position. Die Reihenfolge gilt je Modus (Mitglied und Administration), ein Link bleibt in
  seiner Gruppe, neue Einträge reihen sich hinter ihrem bisherigen Vorgänger ein.
  „Standardreihenfolge“ setzt zurück.

- **Datenschutz.** Deine Menü-Reihenfolge ist Teil des Datenexports; beim Zusammenführen zweier
  Konten gilt die des Zielkontos.

- **Tastenkürzel.** Alt+1 bis Alt+9 öffnen die ersten neun Favoriten, Alt+0 die Startseite. Ein leerer oder ausgegrauter Platz zeigt einen Hinweis. Die Tasten ruhen in Dialogen und im Admin-Modus und lassen sich im Profil unter „Darstellung" abschalten.

- **Dialog „Tastenkürzel".** Er listet die Tasten und öffnet sich über das Profilmenü und den Schnellzugriff.

- **Dashboard-Widgets.** Neu im Katalog: „Nächster Einsatz“ zeigt die nächsten Einsätze deiner Einheiten und die, für die du angemeldet bist (Zeilenzahl einstellbar), „Hangar-Bereitschaft“ zeigt, wie viele deiner Schiffe einsatzbereit sind. Beide aktualisieren sich live.

- **Dashboard-Widgets.** Neu im Katalog: „Ich bearbeite“ zeigt die Aufträge, bei denen du als Bearbeiter eingetragen bist, „Bestand niedrig“ die unterschrittenen Mindestbestände (leerste zuerst) und „Bank“ Kontostand, Ziel und 30-Tage-Trend der Konten, die du einsehen darfst. Alle drei haben Optionen für Zeilen (und Status bzw. Einheit) und aktualisieren sich live.

- **Startseite.** Mit „Als Startseite festlegen“ neben dem Stern im Seitenkopf oder unter „Darstellung“ im Profil wählst du je Modus eine Seite, die nach der Anmeldung, beim Start der installierten App und beim Wechsel in den Administrationsmodus öffnet. Ein Link, der dich zur Anmeldung geschickt hat, hat Vorrang; ist die Seite nicht erreichbar, öffnet das Dashboard. Das Logo führt weiterhin immer zum Dashboard.

- **Alles zurücksetzen.** Im Profil setzt eine bestätigte Aktion Favoriten, ausgeblendete Seiten, Reihenfolge, Tab-Leiste und Darstellung beider Modi, beide Dashboards und beide Startseiten auf den Standard zurück; die Navigation erscheint wieder als Schublade.

- **Dashboard-Widgets.** Neue Widgets „Materialbörse“, „Bedarf & Spenden“ und „Meine Bankanträge“ für das Dashboard; Anzahl und Status sind einstellbar, „Alle anzeigen“ führt zur jeweiligen Seite.

- **Bedarf.** Die Bedarfsliste der Versorgung lässt sich nach „ungedeckt“ und „teilweise gedeckt“ filtern.

- **Dashboard-Widgets.** Neu im Katalog: „Aufträge zu bearbeiten“ (Aufträge, die eine deiner Einheiten bearbeitet), „Materialbedarf“ (offener Materialbedarf) und „Raffinerie: fertig“ (abholbereite Raffinerie-Aufträge). Sie haben Optionen für Zeilen (sowie Einheit bzw. Status) und aktualisieren sich live.

- **Favoriten umsortieren.** Favoriten lassen sich wie Gruppen und Links mit Pfeil-Tasten, Alt+Pfeil hoch/runter oder den Schaltflächen verschieben; Alt+1…9 und die Icon-Leiste folgen der gewählten Reihenfolge.

### Changed

- **Benachrichtigungen (Admins).** Der Hinweis zu Leitungswechseln meldet jetzt ein Leitungsmitglied
  ohne die Rolle KRT Member, auch wenn ihm die Rolle beim Rollenabgleich entzogen wurde; die
  OFFICER-Rolle wird nicht mehr mit den Leitungssitzen verglichen. Ein neuer schreibgeschützter
  Bericht (`scripts/officer-cut-report.sql`) listet vor dem Wegfall von OFFICER alle betroffenen
  Sitze, Freigaben und Regeln.

- **Leitungsposten nur mit KRT-Mitgliedschaft.** Ein Leitungsposten (Staffelrang, SK-Leitung,
  Bereichsleitung, Organisationsleitung, Grand Admiral) kann nur noch an ein Mitglied mit der
  Keycloak-Rolle „KRT Member“ vergeben werden; ein bestehender Posten bleibt erhalten, wenn die Rolle
  später fehlt.

- **Administration.** Der Admin-Modus zeigt einen Admin-Dashboard-Einstieg und 13 Links in den drei
  einklappbaren Gruppen Mitglieder & Organisation, Stammdaten und Betrieb; zusammengehörige Seiten
  sind über Tab-Leisten verbunden.

- **Organisationsstruktur.** Die Staffeln werden im Tab „Staffeln“ verwaltet, samt der Schalter
  „Beförderung aktiv“ und „Auftragsbearbeitung“; der Schalter für Spezialkommandos sitzt in deren
  Liste. Die Systemeinstellungen enthalten diese Schalter nicht mehr.

- **Mitglieder.** Die Mitgliedsseite hat die Tabs Stammdaten, Hangar, Inventar, Blueprints und
  Export; die Mitgliederauswahl der Admin-Seiten für Inventar und Blueprints entfällt.

- **Gefahrenzone.** Bank-Zurücksetzung und „Alle Blueprints löschen“ liegen im neuen Tab
  „Gefahrenzone“ der Systemeinstellungen; `/admin/bank` leitet dorthin weiter.

- **Benachrichtigungsregeln für Offiziere.** Regeln mit dem Ziel „Offizier“ erreichen jetzt die
  Inhaber eines Leitungspostens direkt in der betroffenen Einheit; eine globale Regel für die Rolle
  „OFFICER“ erreicht alle Posteninhaber. Neues, frei wählbares Regelziel „Sitzinhaber“.

- **Einkauf: Leitung einer Einheit.** Die Leitung einer Einheit im Einkauf (Pausieren, Fortsetzen) wird
  über die Offiziersreichweite in genau dieser Einheit erkannt, nicht mehr über eine globale Rolle.

- **Aufträge und Lager ohne Offiziersrolle.** Die Schaltflächen und Schnittstellen für Aufträge,
  Übergaben und das Lager hängen nur noch an Logistiker, Mitglied und Admin; Leitungsposten erhalten
  die Logistiker-Rechte weiterhin über ihren Posten.

- **Offiziers-Menüeinträge nach Reichweite.** Leitung und Beförderungsverwaltung erscheinen in der
  Seitenleiste nach der Offiziers-Reichweite im aktiven Kontext, nicht mehr nach der Rolle „Offizier“;
  die Rollenanzeige folgt ebenfalls der Reichweite.

- **Weniger Sonderfall „Offizier“.** Profitberechnung, Bank-Mitgliedersuche und Blaupausen-Übersicht
  stehen Offizieren nicht mehr allein aufgrund der Rolle offen; Mitglieder und Leitungsposten sind
  unverändert zugelassen.

- **Offiziersrechte nur in der eigenen Einheit (Missionen, Operationen, Hangar).** Finanzbuchungen
  bearbeiten, den Missionseigner ändern und „Bezahlt“ einer Operation zurücknehmen darf, wer
  Offiziersreichweite in der besitzenden Einheit hat. Die Besitzer-Details der Hangar-Übersicht und das
  Zurücksetzen der Ausrüstung zeigen und betreffen nur noch Schiffe aus Einheiten mit Reichweite.

- **Beförderung und Leitung nach Offiziersreichweite.** Beförderungsverwaltung, Mitgliederbewertung
  und Leitungsseite stehen Mitgliedern mit Leitungssitz nur noch für die eigene Einheit offen; Admins
  behalten Zugriff auf alles.

- **Rangbereich nach Leitungssitz.** Mitglieder mit Leitungssitz erhalten die Ränge 1–12, andere
  KRT-Mitglieder 13–20, Admins 1–20; die Officer-Rolle in Keycloak spielt dafür keine Rolle mehr.

- **Offiziersseiten zeigen nur die eigene Reichweite.** Mitgliederliste, Bewertungen, Themen, Kategorien, Rangvoraussetzungen und Eignung der Beförderungsverwaltung beschränken sich auf die Einheiten mit Leitungssitz; wer in Staffel B nur Mitglied ist, sieht dort nichts davon.

- **Lager: Mindestbestände bei Löschung und Deaktivierung.** Wird ein Material gelöscht, entfallen
  seine Mindestbestände und werden je Eintrag im Audit-Log festgehalten. Bei einer deaktivierten
  Einheit oder einem nicht mehr gelisteten Katalogeintrag bleiben sie gespeichert, werden aber
  ausgeblendet und kehren mit der Reaktivierung zurück.

- **Persönliche Daten nur für Admins.** Rollen, Berechtigungen, Logistiker-/Einsatzmanager-Flags, Beitrittsdatum und Discord-Verknüpfung anderer Mitglieder sieht nur noch die Administration, auch als Logistiker oder Leitung. Die Beschreibung sehen alle Mitglieder; den Benutzernamen nur, wenn kein Anzeigename gesetzt ist.

- **Einsatzleitung sichtbar.** Eigentümer und Einsatzmanager einer Mission sehen alle, die die Mission sehen, nur mit Namen.

- **Einsatzmanager pro Einheit.** Wer in einer Einheit Einsatzmanager ist, verwaltet nur deren Missionen
  und Operationen, nicht die einer anderen Einheit. Missionen und Operationen ohne Einheit verwalten nur
  Einsatzmanager der Organisationsleitung oder eines Bereichs. Die Schaltflächen folgen der angepinnten
  Einheit.

- **Logistiker und Einsatz-Manager.** Eine Logistiker- oder Einsatz-Manager-Berechtigung in einem Bereich gilt jetzt auch für die Staffeln und Spezialkommandos darunter, in der Organisationsleitung für alle Einheiten; das gilt auch für direkt vergebene Rechte und bei gewählter Einheit.

- **Logistiker-Schaltflächen folgen der angepinnten Einheit.** Lager, Aufträge und Raffinerie zeigen Logistiker-Bedienelemente nur, wenn du in der angepinnten Einheit Logistiker bist (ohne Pin: in irgendeiner deiner Einheiten).

- **Offizier-Rechte nur mit Leitungsposten.** Von Hand vergebene Officer ohne Leitungsposten verlieren ihre Offizier-Rechte; sie gelten künftig nur in der Einheit, die der eigene Posten erreicht, auch in der ungepinnten Ansicht.

- **Navigation.** Mitglieder sehen rund 10 Links in den vier Aufgabengruppen Einsatz & Flotte,
  Logistik, Handel und Staffel (Bankmitarbeitende zusätzlich Kartellbank), alle Gruppen offen.
  Zusammengehörige Seiten sind Tabs einer Seite, zum Beispiel Missionen · Operationen oder
  Lager · Mindestbestände; Leitung und Beförderungsverwaltung erscheinen als Tabs nur mit
  Berechtigung.

- **Kopfzeile und Fußzeile.** Das Logo führt zur Startseite und die Glocke zu den
  Benachrichtigungen; beide haben keinen Menülink mehr. Die Star-Citizen-Links stehen in der
  Fußzeile.

- **Lager.** „Mein Lager“ und „Globales Lager“ sind Optionen des Lager-Tabs (`/inventory?storage=my`
  bzw. `storage=all`); die alten Adressen leiten mit den Filtern dorthin um.

- **Leitung: Kommandoleiter ohne Kommandogruppe.** Kommandoleiter und stellv. Kommandoleiter lassen
  sich jetzt wie Ensigns ohne Kommandogruppe ernennen („— allgemein —"); je Staffel sind bis zu vier
  von jedem Rang möglich. Im Organigramm erhält ein Kommandoleiter ohne Gruppe ein eigenes Kommando,
  ein Stellvertreter ohne Gruppe steht direkt unter der Staffelleitung.

- **Admin-Dashboard.** Der Admin-Modus hat ein eigenes, anpassbares Dashboard: der Hub mit allen Verwaltungsseiten sowie die Widgets Offene Löschanträge, Discord-Registrierungen, Sync- & Importstatus und Offene Nutzungsbedingungen. Die Information wird direkt im Widget bearbeitet oder entfernt; die frühere Seite leitet auf das Dashboard um.

- **Dashboard „Meine Bankanträge".** Das Widget lädt nur noch die angezeigten Anträge samt Gesamtzahl vom Server, und seine Einträge sowie „Alle anzeigen" öffnen direkt den Tab „Meine Anträge" der Org-Einheit-Bank.

- **Startseite wählen.** Die Auswahl der Startseite im Profil gruppiert die Seiten nach ihrer
  Navigationsgruppe; gleich benannte Seiten (z. B. mehrere „Aufträge“) sind dadurch unterscheidbar.

- **Raffinerie-Liste.** Die Aktion „Einlagern“ erscheint nur noch bei Aufträgen, die du bearbeiten darfst – als Besitzer oder als Logistiker der zugehörigen Einheit, auch über eine Bereichs-Zuweisung.

- **Beförderung nur in Einheiten mit aktivierter Beförderung.** Bewertungen, Beförderungsverwaltung
  und die zugehörigen Menüeinträge zählen nur noch Einheiten, in denen die Beförderung eingeschaltet
  ist. Ein Offiziersposten in einer Einheit ohne Beförderung öffnet dort nichts mehr; ohne
  Beförderungs-Einheit in Reichweite verschwinden die Einträge samt Favoriten und Startseiten.

- **Admin-Dashboard.** Offene Löschanträge, Discord-Registrierungen und offene Nutzungsbedingungen aktualisieren sich live, sobald sich etwas ändert; der Sync- & Importstatus folgt dem Ende eines Laufs ebenso.

- **Sync- & Importstatus.** Das Widget zählt die Läufe im gewählten Zeitraum genau (nicht mehr nur den letzten Lauf).

### Removed

- **Betrieb.** Die einmaligen Skripte für die Host-Layout-Migration und die Realm-Umbenennung sind entfernt, beide Hosts sind migriert; Tag `v1.20.2` enthält sie samt Runbook noch.

- **Rolle „Officer“.** Die Keycloak-Rolle OFFICER entfällt: Offizier-Rechte ergeben sich nur noch aus dem Leitungsposten und gelten nur in der Einheit, die der Posten erreicht. Von Hand vergebene Officer ohne Posten verlieren ihre Offizier-Rechte; Mitgliederlisten setzen die Rolle „KRT Member“ voraus.

- **Sonderkonten.** Die Sichtbarkeits- und Freigabegrenzen für „Alle Offiziere“ werden entfernt und im Bank-Audit-Log als Systemereignis festgehalten. Benachrichtigungsregeln für die Rolle OFFICER gehen an die Inhaber von Leitungsposten.

- **Sonderkonten.** Die Freigaben „Alle Logistiker“ und „Alle Mission-Manager“ entfallen, weil ein Sonderkonto keine eigene Einheit hat und die Rolle so in jeder Einheit galt. Bestehende Freigaben und Limits werden entfernt und im Bank-Audit-Log als Systemereignis festgehalten; Sichtbarkeit kommt nur noch aus Bankrollen, „Alle Mitglieder“ und Einzelfreigaben.

### Fixed

- **Logistiker pro Einheit.** Logistiker-Rechte in Lager, Aufträgen, Eintragungen und Raffinerie gelten
  nur noch für die Einheit, in der du Logistiker bist. Eine bloße Mitgliedschaft in einer anderen
  Einheit gibt dort keine Logistiker-Rechte; ist eine Einheit angepinnt, zählt nur diese.

- **Benachrichtigungs-Glocke.** Der Zähler an der Glocke wird von Screenreadern nicht mehr doppelt vorgelesen; der zugängliche Name bleibt „Benachrichtigungen öffnen“.

- **Dashboard-Widgets.** Schlägt das Laden eines Widgets fehl oder wird es verweigert, zeigt nur dieses Widget einen Fehlerhinweis mit „Erneut versuchen“; die anderen laden weiter.

- **Auftragsliste.** Die Materialanzahl am „Materialien“-Knopf hat jetzt genug Kontrast (WCAG AA).

- **Rechte-Kaskade.** Logistiker- und Missionsmanager-Rechte auf einem Bereich gelten jetzt auch für interne Missionen, Lagerzeilen und Raffinerieaufträge der Einheiten darunter.

- **Aufträge.** Die Liste „Alle“ zeigt auch Mitgliedern ohne Profit-Zugang die Aufträge, denen sie zugewiesen sind.

- **Mindestbestände.** Beim Bearbeiten eines Mindestbestands mit inzwischen deaktivierter Qualitätsstufe bleibt die Stufe erhalten, statt still entfernt zu werden.

- **Navigation.** Favoriten, ausgeblendete Seiten und Startseiten für Leitung, Beförderungsverwaltung oder Aufträge verschwinden, sobald das Recht in keiner Einheit mehr besteht; Startseiten werden dabei ebenfalls bereinigt.

- **Listen.** Logistiker- und Missionsmanager-Rechte auf einem Bereich gelten nun auch in den Listen für Lager, Raffinerie, Aufträge, Missionen und Operationen der Einheiten darunter; Dashboard-Widgets ohne das nötige Recht werden entfernt.

- **Navigation und Startseite.** Eine Seite kann auch bei gleichzeitigen Änderungen nicht mehr zugleich Favorit und ausgeblendet sein, und das Verschieben von Widgets setzt deren Optionen nicht mehr zurück.

- **Startseiten-Widgets.** „Bestand niedrig“ und „Raffinerie: fertig“ aktualisieren sich von selbst, „Benachrichtigungen“ zeigt ungelesene Einträge auch hinter vielen gelesenen, und ein Ladefehler zeigt den Fehlerzustand mit Neu-laden-Schaltfläche.

- **Icon-Leiste.** Die Leiste folgt Änderungen an Favoriten, ausgeblendeten Seiten und Reihenfolge sofort, und der Admin-Schalter nutzt die eingestellte Admin-Startseite.

- **Dashboard.** Ein offenes Dashboard übernimmt Widgets und Einstellungen, die du in einem anderen Fenster gespeichert hast, spätestens nach zehn Minuten; im Anpassen-Modus bleibt die Seite unverändert.

- **Nächster Einsatz.** Die Übersicht „Nächster Einsatz“ zeigt keine öffentliche Mission mehr, deren
  übergeordnete interne Mission du nicht sehen darfst; eine Mission-Manager-Berechtigung auf der
  übergeordneten Einheit zählt für eingetragene Einsätze mit.

- **Raffinerie.** Der Name und der geplante Start einer Mission, die du nicht sehen darfst, erscheinen
  nicht mehr an einem verknüpften Raffinerieauftrag.

- **Raffinerie und Lager im Namen anderer.** Wer Logistiker über eine Bereichs- oder
  Organisationsleitungs-Zuweisung ist, kann jetzt auch die Raffinerieaufträge von Mitgliedern darunterliegender
  Einheiten auflisten und im Namen dieser Mitglieder anlegen oder einlagern; zuvor lieferte die Liste 403.

- **Lager lädt schneller.** Die „niedrig"-Markierung im Lager liest nur noch den Lagerbestand und nicht mehr die offenen Aufträge und Bedarfe.

- **Navigation.** Das Aufräumen von Startseiten setzt keine zuvor gespeicherte Darstellung mehr zurück. Das Menü der Icon-Leiste lässt sich nach einer Aktualisierung weiter über den Avatar öffnen. Die Mitgliedersuche findet auch direkte Stellvertreter von Kommandoleitern im Organigramm.

- **Ankauf und Beschaffung.** „Ankauf“ bleibt neben „Bedarf & Spenden“ als Favorit, Start- und Tab-Seite wählbar. Die Tabs „Eingehende Spenden“, „Statistik“, „Partner“, „Handelsbeauftragte“ und „Bericht“ lassen sich ebenfalls als Favorit, Start- und Tab-Seite wählen.

- **Discord-Anmeldung.** Nach einer abgelehnten Discord-Anmeldung startet ein neuer Versuch im selben
  Browser wieder sauber, statt immer zur Anmeldeseite zurückzuspringen. Wer die Rolle KRT-Mitglied
  gerade erst bekommen hat, kommt so ohne Warten oder Browserwechsel hinein. Die Ablehnungsseite
  erklärt jetzt auch, dass das Verbinden einer anderen Anwendung (z. B. VerseKit) nur Mitgliedern
  offensteht.

### Security

- **Interne Missionen.** „Nächster Einsatz“ und die Einsatz-Zusammenfassung der Startseite zeigen Mitgliedern ohne Einheit nur noch öffentliche Missionen; interne Missionen sehen nur Mitglieder der jeweiligen Einheit.

- **Missionen ohne Einheit.** Eine Mission ohne verantwortliche Einheit kann nicht mehr „intern“ sein; bestehende Fälle sind öffentlich gestellt, das Formular sperrt den Schalter ohne Einheit.

- **Einsatz-Finanzen.** Die Finanzansicht einer Operation zeigt eine interne Mission einer anderen Einheit ohne Namen als „Interne Mission einer anderen Einheit“; der Betrag bleibt in der Summe.

- **Aufträge.** Wer einem Auftrag nur zugewiesen ist, sieht in den verknüpften Lagerbeständen keine Namen und Startzeiten interner Missionen mehr, die er nicht lesen darf; die Menge bleibt sichtbar.

- **Leitungssitz ohne KRT Member.** Ein behaltener Leitungssitz, dessen Inhaber die Rolle KRT Member verloren hat, verleiht keine Logistiker- oder Einsatzmanager-Rechte mehr. Ausdrücklich gesetzte Logistiker- und Einsatzmanager-Markierungen bleiben bestehen.

## [v1.20.2](https://github.com/krt-profit/basetool/releases/tag/v1.20.2) - 2026-10-31

### Added

- **Bedarf & Spenden.** Ein Bedarf lässt sich beim Anlegen und Bearbeiten mit einem offenen Auftrag
  der Einheit verknüpfen. Leitung und Logistiker sehen am Bedarf, wie viel der Auftrag schon im
  Bestand hat, mit dem Hinweis „Auftrag gedeckt“. Der Bestand zählt weiterhin nicht als Spende.

- **Bedarf & Spenden.** Leitung und Logistiker einer Einheit bekommen eine Benachrichtigung, sobald
  der mit einem offenen Bedarf verknüpfte Auftrag das Material im Bestand hat. Die Meldung
  verschwindet, wenn der Bedarf erfüllt oder zurückgezogen wird.

- **Bedarf & Spenden.** Im Fenster „Spende anmelden“ lässt sich direkt ein Bestand aus dem eigenen
  Lager auswählen, mit Ort, Qualität und freier Menge. Der Bestand bleibt vorgemerkt bei dir und wird
  erst umgebucht, wenn die Einheit die Spende annimmt.

- **Lager.** Beim Umbuchen gibt es die Umbuchungsart „Als Spende für einen Bedarf“. Sie meldet den
  Bestand als Spende für einen passenden offenen Bedarf an; umgebucht wird erst, wenn die Einheit die
  Spende annimmt, und erst dann zählt sie für den Bedarf.

- **Benachrichtigungen.** Ein Klick auf eine Benachrichtigung – in der Glocke oder unter
  „Benachrichtigungen" – öffnet direkt die betroffene Stelle, etwa den fertigen Raffinerieauftrag,
  und markiert die Benachrichtigung dabei als gelesen. Auf Listenseiten wird der Eintrag angesprungen
  und hervorgehoben.

### Changed

- Abhängigkeiten: Spring Boot 4.1.2 (mit Tomcat 11.0.27 und Netty 4.2.19), Flyway 13.12, springdoc 3.2, Jackson 2.22.4/3.2.4 sowie aktuelle Images für Grafana, Tempo, Alloy, Alertmanager, redis_exporter, lego, PostgreSQL 18, Redis 8, Keycloak 26.8 und Temurin 25. Keine Änderung an Oberfläche oder Konfiguration.

- Build und CI: Gradle 9.8.2, Node.js 26 LTS für die Frontend-Werkzeuge und Redoc 3 für die Exchange-API-Referenz.

### Fixed

- Profit calculation: the result table is marked busy (`aria-busy`) while a calculation loads, so screen readers wait for the rows and the phone-layout check measures the finished table.

## [v1.20.1](https://github.com/krt-profit/basetool/releases/tag/v1.20.1) - 2026-10-26

### Security

- **Build-Werkzeuge.** `filelock` 4.2.1 in der ansible-lint-Toolchain der CI und `fast-uri` 3.1.9
  im Lint-Werkzeug des Frontends schließen sieben Dependabot-Meldungen. Die ausgelieferten
  Anwendungen sind nicht betroffen.

- **Backup.** Die Hilfscontainer der Sicherung schreiben die gelesenen Schlüssel, Zertifikate und
  Monitoring-Daten nicht mehr zusätzlich ins Systemjournal des Servers.

- **Build-Werkzeuge.** Node.js 24.22.1 für die Frontend-Lints schließt die Brotli-Lücke
  CVE-2026-111497 im Build. Die ausgelieferten Anwendungen sind nicht betroffen.

## [v1.20.0](https://github.com/krt-profit/basetool/releases/tag/v1.20.0) - 2026-10-25

### Changed

- **Neue Anmeldung einmalig.** Der Keycloak-Realm heißt jetzt `basetool` statt `iri`; alle melden sich einmal neu an, externe Austausch-Clients stellen auf den neuen Issuer `https://profit-base.online/auth/realms/basetool` um. Der Desktop-Extractor braucht dafür v2.13.0. Die Daten der Staffeln bleiben unverändert.

- **Umgebungsvariablen `BASETOOL_*`.** Aus `IRI_<NAME>` wird `BASETOOL_<NAME>` ohne Übergangszeit (`IRI_BASETOOL_VERSION` wird `BASETOOL_VERSION`); lokale `.env`-Dateien umstellen mit `sed -i 's/^IRI_BASETOOL_VERSION=/BASETOOL_VERSION=/; s/^IRI_/BASETOOL_/' .env`. Die Sandbox-/E2E-Realmdatei heißt jetzt `docker/sandbox/keycloak/realm-basetool.json`.

- **Host-Layout für Betreiber.** Der Host nutzt `/opt/basetool`, `/etc/basetool`, `/var/lib/basetool`, `/var/log/basetool` und `/var/cache/basetool`; die Umgebungsdatei `/etc/basetool/basetool.env` liegt außerhalb des Release-Baums. Ablauf der Umstellung: `docs/HOST_LAYOUT_MIGRATION_RUNBOOK.md`.

### Fixed

- Release-SBOMs (CycloneDX) tragen jetzt die echte Release-Version statt `0.0.1-SNAPSHOT`: `release-prepare.yml` übergibt die Version an Gradle (`-PreleaseVersion`), und `verifyCyclonedxBom` bricht ab, wenn die Version im SBOM nicht stimmt.

## [v1.19.13](https://github.com/krt-profit/basetool/releases/tag/v1.19.13) - 2026-10-24

### Changed

- **Tabellen.** Die abwechselnd grauen Tabellenzeilen heben sich deutlicher voneinander ab, sodass
  man eine Zeile in breiten Tabellen leichter mit dem Auge verfolgen kann.

## [v1.19.12](https://github.com/krt-profit/basetool/releases/tag/v1.19.12) - 2026-10-24

### Added

- **Interner Keycloak-Rückkanal.** Mit `IRI_KEYCLOAK_BACKCHANNEL_URI` holt das Frontend Token,
  Schlüssel und Benutzerdaten direkt über die interne Keycloak-Verbindung statt über die öffentliche
  Edge; Anmeldung und Token-Erneuerung hängen dann nicht mehr an der Edge. Ohne den Wert bleibt
  alles wie bisher (REQ-SEC-087).

## [v1.19.11](https://github.com/krt-profit/basetool/releases/tag/v1.19.11) - 2026-10-23

### Added

- **Blueprints: echte Werte.** Die Rezeptansicht unter „Mein Inventar" zeigt den Grundwert des
  Gegenstands und den Wert bei der gewählten Qualität, etwa „Integrity 550 → 605 +10 %" oder
  „Min Temp -61 → -67,1 °C". Der Qualitätsfaktor steht als Prozent-Änderung da („+10 %" statt
  „×1,10"). Die Werte kommen aus dem SC Wiki; die drei Rückstoß-Werte zeigen nur die Änderung, weil
  keine Quelle sie liefert.

### Fixed

- **Aufträge.** In der Item-Tabelle eines Auftrags stehen die Zahlen „Hergestellt“ und „Geliefert“
  wieder in derselben Zeile wie ihr Fortschrittsbalken, statt darunter umzubrechen.

- **Tabellen.** Tabellen in Auftragsdetails, Organisationsleitung, Operations-Finanzen und der
  Rezeptansicht der Blueprints heben sich wieder von der Fläche dahinter ab.

- **Mein Inventar.** In der Rezeptansicht der Blueprints nennt „limitiert durch“ jetzt alle
  begrenzenden Materialien statt nur des ersten, und die Materialspalte der Zutaten steht wieder
  sauber in der Tabelle.

- **Tabellen.** Zeilen wechseln sich wieder farblich ab, auch wo aufklappbare Detailzeilen
  dazwischen stehen (Aufträge, Material-Bedarf, Bank) und in der Preis-Matrix der Materialien.

## [v1.19.10](https://github.com/krt-profit/basetool/releases/tag/v1.19.10) - 2026-10-23

### Security

- **Server-Netzwerk.** Der Server nimmt keine umgeleiteten Netzwerkrouten (ICMP-Redirects) mehr an
  und verwirft gefälschte Absender. Die Firewall schließt einen ungenutzten Dienst. Wer sich
  wiederholt falsch per SSH anmeldet, wird schneller gesperrt und bei Wiederholung eine Woche lang
  auf allen Ports (REQ-OPS-053).

## [v1.19.9](https://github.com/krt-profit/basetool/releases/tag/v1.19.9) - 2026-10-23

### Changed

- **Alloy-Pin auf v1.21.0.** Der Compose-Pin folgt dem Host-Paket, das auf Produktion bereits v1.21.0
  ausführt; die Konfiguration bleibt unverändert und ist gegen das neue Image geprüft.

- **Betrieb.** Der Server prüft auf neue Versionen jetzt fest zu jeder vollen fünften Minute
  (:00, :05, :10 …) statt zu wandernden Zeitpunkten. Damit ist vorhersehbar, wann ein freigegebenes
  Update spätestens ankommt.

## [v1.19.8](https://github.com/krt-profit/basetool/releases/tag/v1.19.8) - 2026-10-23

## [v1.19.7](https://github.com/krt-profit/basetool/releases/tag/v1.19.7) - 2026-10-23

### Security

- **Server-Zugang.** Nach einer sudo-Anmeldung bekommen andere Sitzungen desselben Kontos nicht
  mehr zehn Minuten lang Root-Rechte. Die Prüfsuite fragt das sudo-Passwort einmal ab und gibt es
  pro Befehl verdeckt weiter (REQ-OPS-052).

## [v1.19.6](https://github.com/krt-profit/basetool/releases/tag/v1.19.6) - 2026-10-23

### Fixed

- **Schiffstypen.** Zwölf Schiffe standen doppelt im Katalog, z. B. San'tok.yāi, Ares Star Fighter
  Inferno und Ion, Nova und Stinger. Sie sind jetzt je ein Eintrag mit dem Namen aus dem Spiel;
  Hangar-Schiffe, Missionseinheiten und Items hängen am verbleibenden Eintrag.

- **Monitoring.** Das Dashboard *SSH / host auth* zeigt fehlgeschlagene und erfolgreiche Anmeldungen
  sowie sudo-Fehler wieder an statt „No data“. Neu sind die Erkennungen und Sperren von fail2ban und
  die häufigsten auffälligen Adressen. `SshFailedAuthSpike` und `SudoAuthFailure` erkennen jetzt die
  Logzeilen, die die Rocky-Server tatsächlich schreiben.

### Security

- **Server-Zugang.** Auf Test- und Produktionsserver meldet sich der Betrieb mit einem persönlichen
  Konto per SSH-Schlüssel an, dessen `sudo` ein Passwort verlangt. `root` kann sich nicht mehr per
  SSH anmelden. Die Ansible-Rolle sperrt `root` erst in einem Lauf, der das neue Konto selbst
  benutzt hat (REQ-OPS-052).

## [v1.19.5](https://github.com/krt-profit/basetool/releases/tag/v1.19.5) - 2026-10-21

### Changed

- Login: a failed username/password sign-in now says that an account registered through Discord has no password and signs in with the Discord button.

- Waiting page for a pending registration: it now says the page need not stay open, that no message arrives once approved, and that Discord members sign in again through "Mit Discord anmelden".

### Fixed

- **Tabellen in Karten.** Eine Tabelle innerhalb einer Karte trägt nicht mehr dasselbe Grau wie
  die Karte, sondern hebt sich dunkler ab – etwa unter „Mitglied bearbeiten → Mitgliedschaften",
  im Einkauf, in den Einstellungen und bei den verbundenen Anwendungen. Der Staffel-Block im
  Reiter „Mitgliedschaften" hebt sich ebenso vom Panel ab.

## [v1.19.4](https://github.com/krt-profit/basetool/releases/tag/v1.19.4) - 2026-10-21

### Added

- **Überwachung der Anmeldungen je Exchange-Client.** Keycloak zählt seine Ereignisse jetzt je Client und auch für den Gerätefluss (`KC_EVENT_METRICS_USER_TAGS` mit `clientId`, `oauth2_device_*`-Ereignisse); `ExchangeClientDeviceLoginSurge` und `ExchangeClientTokenRequestSurge` melden, wenn ein Client in einer Stunde mehr als das Dreifache seiner üblichen Stunde erreicht, `KeycloakEventMetricsUntagged`, wenn die Client-Kennung fehlt; das Exchange-Dashboard zeigt die Ereignisse je Client (REQ-XCH-028, ADR-0303).

- **Browser-Erweiterungen als Exchange-Clients.** Erweiterungen für Chrome, Edge und Firefox (Manifest V3) können unter Auflagen zugelassen werden: DPoP-Schlüssel nicht exportierbar, Refresh-Token nur in `storage.local`, Host-Rechte nur für die gelesenen Seiten und den Exchange-Host. Das Ingest-Gateway beantwortet dafür CORS auf `/exchange/**` für die feste ID jeder freigegebenen Erweiterung, aus Store oder `key` im Manifest (`IRI_EXCHANGE_CORS_EXTENSION_ORIGINS`) und Firefox-Erweiterungen, ohne Credentials; `Exchange-Client-Agent` ersetzt für die Mindestversion den nicht setzbaren `User-Agent` (REQ-XCH-024, REQ-XCH-027, ADR-0303).

- **„Mit Gebühr" bei Einzahlungen.** Offene Einzahlungsanträge (Antragsliste der Bank, eigene und fremde Anträge der Org-Einheiten-Bank) sowie das Antrags- und das Direktbuchungs-Modal zeigen unter dem Betrag klein, wie viel inklusive Überweisungsgebühr überwiesen werden muss, damit der Betrag auf dem Konto ankommt. Den Gebührensatz dürfen dafür jetzt alle angemeldeten Mitglieder lesen (REQ-BANK-065).

### Changed

- **Browser-Erweiterungen: Herkunft an den Client gebunden, kürzere Leerlaufzeit.** Das Ingest-Gateway nimmt eine `chrome-extension://`-Herkunft nur noch mit dem Token des Clients an, für den sie freigegeben ist, und `moz-extension://` nur für Clients mit Firefox-Build; alles andere endet mit `403 ORIGIN_NOT_ALLOWED` (`IRI_EXCHANGE_CORS_EXTENSION_ORIGINS` jetzt als `<clientId>=<origin>`, neu `IRI_EXCHANGE_CORS_FIREFOX_CLIENTS`). Erweiterungs-Clients müssen sich nach 14 statt 30 Tagen ohne Nutzung neu anmelden, und jede Release mit geänderten Manifest-Rechten wird vor der Auslieferung erneut geprüft (REQ-XCH-027, ADR-0304).

- **Tausendertrennzeichen in aUEC-Feldern und Benachrichtigungen.** Alle Eingabefelder für aUEC (Bank, Org-Einheiten-Bank, Einkauf, Raffinerie, Einsatz-Finanzen, Bedarf, Lager-Verkauf) setzen die Trennpunkte schon beim Tippen, ohne die Eingabe zu stören; gesendet wird weiterhin der reine Zahlwert. Beträge in Benachrichtigungen erscheinen als `3.000.000` statt `3000000` (REQ-UI-037, REQ-NOTIF-031, ADR-0305).

- **Zahlen in der Sprache der Seite.** Alle Eingabefelder für Zahlen — aUEC-Beträge, SCU- und
  Stückmengen, Qualität, Anzahlen, Prozent, Frequenzen und mehr — setzen Tausender- und
  Dezimaltrennzeichen beim Tippen nach der eingestellten Sprache: `1.999.999,0` auf Deutsch,
  `1,999,999.0` auf Englisch. SCU-Mengen nehmen weiter drei Nachkommastellen, gesendet wird der reine
  Zahlwert. Auch alle angezeigten Zahlen — Beträge, Kontostände, Preise, Mengen, Frequenzen,
  „Mit Gebühr" und Benachrichtigungen — folgen der Sprache, Mengen bekommen Tausendertrennzeichen
  (REQ-UI-037, REQ-UI-038, REQ-INV-042, REQ-INV-043, REQ-NOTIF-031, ADR-0305).

### Fixed

- **Alert `KeycloakLoginErrorSpike` feuert wieder.** Keycloak 26 meldet fehlgeschlagene Logins als `event="login"` mit gesetztem `error`-Label, nicht als `login_error`; die Regel filtert jetzt so und summiert pro Realm, ein promtool-Test deckt sie ab (Monitoring, REQ-OBS-011).

## [v1.19.3](https://github.com/krt-profit/basetool/releases/tag/v1.19.3) - 2026-10-20

### Added

- **Hangar-Import aus der „Star Citizen: Hangar Extension“.** „Schiffsliste importieren“ nimmt jetzt auch das JSON (`my-fleet-*.json`) und das CSV (`my-hangar-*.csv`) der Browser-Erweiterung an; übernommen werden nur Schiffe, keine Skins, Ausrüstung oder Komponenten. Gespeichert werden der Entwicklungsstand („Flugfähig“, „Konzept“, „In Produktion“) sowie Pledge-ID, -Datum, -Preis, schmelzbar und verschenkbar, sichtbar nur für dich und die Administration; ein erneuter Import oder das CSV nach dem JSON legt keine Schiffe doppelt an, sondern ergänzt die vorhandenen (Migration V309, REQ-HANGAR-015, ADR-0295).

### Changed

- **Kacheln heben sich vom Hintergrund ab.** Die Material-Kacheln der Material-Übersicht, die Statistik-Karte unter „Meine Spenden“ die Kennzahl-Kacheln in Materialbörse, Materialgesuch und „Meine Beurteilungen“ sowie die Kontokacheln der Kartellbank und der Org-Einheiten-Bank nutzen jetzt die dunklere Inset-Fläche des Design Systems (`.card--inset`, `.kpi-total--inset`, `.kpi-card--inset`) statt derselben Farbe wie das umgebende Panel.

### Fixed

- **Reihenfolge ändern ohne Ziehen.** Die Prioritäten-Warteschlange unter „Aufträge“ und die Frequenztypen unter „Einsatzdaten verwalten“ lassen sich jetzt auch mit Pfeil-Knöpfen je Zeile oder mit Alt+Pfeil hoch/runter umsortieren; der Fokus bleibt auf dem verschobenen Eintrag, ein Screenreader hört die neue Position. Ziehen bleibt am Desktop zusätzlich erhalten, auf Touch-Geräten entfällt es (WCAG 2.5.7, REQ-UI-031).

- **Trennpunkt in gestapelten Tabellen.** Auf dem Handy steht der `·` zwischen zwei Zellen nicht mehr am Zeilenende, wenn sich das Layout nach dem Laden noch verschiebt (z. B. in der Profitrechnung, wenn die Schrift nachlädt).

- **Mitgliedsrang: Bereich 13–20 für KRT-Mitglieder wird wieder geprüft.** Die Rangprüfung verglich den Rollennamen „KRT Member“ mit dem Code `KRT_MEMBER` und griff deshalb bei normalen Mitgliedern nie; ein Rang unter 13 oder über 20 wird jetzt mit `RANK_OUTSIDE_ROLE_RANGE` bzw. als ungültig abgelehnt (`UserService`, REQ-ROLE-007).

## [v1.19.2](https://github.com/krt-profit/basetool/releases/tag/v1.19.2) - 2026-10-20

### Changed

- **Fan-Site-Hinweis von CIG auf jeder Seite.** Startseite, Fußzeile und auf dem Handy das Menü zeigen jetzt den von CIG vorgeschriebenen Fan-Site-Hinweis im Wortlaut und einen Link zur offiziellen Star-Citizen-Website; ungenutzte Herstellerlogos wurden entfernt (REQ-UI-018, ADR-0296).

## [v1.19.1](https://github.com/krt-profit/basetool/releases/tag/v1.19.1) - 2026-10-20

### Changed

- **Eingangsmenge im Raffinerieauftrag optional.** Beim Anlegen und Bearbeiten darf die Eingangsmenge eines Materials leer bleiben; sie wird als `0` gespeichert und gilt damit als „nicht eingegeben“, die Übersicht zeigt dann keine Units. Qualität und Ausgangsmenge bleiben Pflicht, alle Pflichtfelder samt Dauer und Materialspalten tragen das orange Sternchen (REQ-REFINERY-025).

### Fixed

- **Farben wie auf das-kartell.org.** Die Palette stammt jetzt aus Messungen im Browser statt aus HDR-Screenshots: dunklerer Hintergrund `#0F0F0F`, Panels `#282C30`, Kopfleiste `#1A1D21`, das Orange wieder `#E77E23`, dazu die originalen Logos und Icons (REQ-UI-002, ADR-0294).

- **Seitenauswahl auf dem Handy.** Die Auswahl „Einträge pro Seite“ unter langen Listen ragte auf schmalen Bildschirmen über die Karte hinaus; die Knöpfe brechen jetzt in eine zweite Zeile um (REQ-UI-009).

- **Materialbeschreibung mit Zeilenumbrüchen.** Beschreibungen aus den Spieldaten (P4K-Import) zeigten Zeilenumbrüche als `\n` im Text, etwa bei Sunset Berries. Der Import speichert sie jetzt als echte Umbrüche, Migration V308 korrigiert die vorhandenen Einträge, und die Materialseite zeigt jede Zeile für sich (REQ-DATA-025).

- **Raffinerieauftrag anlegen bei Mitgliedschaft in Staffel und Bereich.** Das Formular zeigt jetzt die Auswahl „Zuordnen zu“, wenn der Besitzer mehreren Organisationseinheiten gleich welcher Art angehört; vorher fehlte sie, und jedes Anlegen scheiterte mit der falschen Meldung „Materialien sind ungültig oder fehlen.“ Eine fehlende Einheit wird nun auch als solche gemeldet (REQ-ORG-023).

- **„Abbrechen“ in den Dialogen von „Einsatzdaten verwalten“.** Der Abbrechen-Button der Dialoge für Staffeln, Aufgaben und Frequenztypen schließt den Dialog wieder; bisher reagierte nur das ✕ (REQ-UI-013).

- **Gleich hohe Kopfzeile der Lagertabellen.** Bricht eine Spaltenüberschrift um, etwa „Kontext / Zuordnung“ auf dem Handy, sind alle Kopfzellen jetzt gleich hoch und die orange Linie liegt durchgehend auf einer Höhe (REQ-UI-009).

- **Sichtbare Ränder der Material-Kacheln.** Die Kacheln der Material-Übersicht tragen jetzt den grauen Control-Rand statt der kaum sichtbaren Haarlinie und werden beim Überfahren orange (REQ-UI-028).

- **Einsatz: Frequenz eines Frequenztyps entfernen.** Unter Verwaltung → Organisation → Frequenztypen hat jede gesetzte Frequenz neben dem Stift jetzt einen Löschen-Knopf; vorher ließ sie sich nur ändern, nie entfernen. Danach steht der Typ ohne Wert da und verschwindet aus dem Funk-Panel der Übersicht.

## [v1.19.0](https://github.com/krt-profit/basetool/releases/tag/v1.19.0) - 2026-10-19

### Changed

- **Materialien, Orte und Schiffstypen seitenweise.** `/admin/materials`, `/admin/locations` und die Schiffstypen unter `/ship-data` zeigen 25, 50 oder 100 Einträge pro Seite mit Seitenleiste statt aller Zeilen auf einer Seite; die Suche sucht serverseitig über den ganzen Katalog, und die Zähler nennen die Gesamtzahl. Die Listen-Endpunkte für Materialien, Orte und Schiffstypen nehmen dafür den optionalen Parameter `query` an (REQ-ADMIN-004, ADR-0293).

- **Neues Erscheinungsbild im Stil der Website.** Das Basetool steht nicht mehr auf Schwarz, sondern auf den Grautönen von das-kartell.org (Seite `#202020`, Panels `#35393D`, Leisten `#2A2D31`) mit 4 px Rundung, und die Hausfarbe ist `#FB8A28`. Bedienelemente haben Füllung und sichtbaren Rand, Bereichs-Tags sind gefüllt; Logos, Favicon, App-Icons, PDFs, Anmeldeseite, Wartungsseite und Exchange-Doku tragen das neue Orange (REQ-UI-002, REQ-UI-003, REQ-UI-007, ADR-0292).

- **Seitenbreiten nach Seitentyp auf breiten Bildschirmen.** Tabellen- und Listenseiten nutzen weiter bis zu 1600 px, Formulare und Textseiten (Profil, Einstellungen, Ankündigung, Auftrag/Einsatz anlegen, Einbuchen, Raffinerieauftrag, Rechtsseiten) bleiben samt Seitenkopf bei 760 px und linksbündig; Hinweise sind höchstens 80 Zeichen breit. Die Einsatzseite hat denselben Seitenrand wie alle anderen Seiten (REQ-UI-009).

### Fixed

- **Einnahme/Ausgabe im Finanzdialog eines Einsatzes auf Touch-Geräten.** Die Umschalter sind wieder 44 px hoch wie jedes andere Bedienelement (REQ-UI-009).

- **Design-System-Abgleich aller Seiten.** Nach einer Kontrolle jeder Seite, jedes Dialogs und Menüs auf allen sechs Geräteklassen haben Eingabefelder wieder sichtbare Ränder, Auswahlen sind nie gefüllte Farbblöcke, grüne und orange Texte sind lesbar, und Listen-Seiten bündeln Suche, Filter und Liste in einem Panel. Overflow-Menüs bleiben auf dem Telefon im Bild, und die Checkbox „Ohne gestohlene“ in der Materialbörse ist wieder sichtbar (REQ-UI-006, REQ-UI-007).

- **Schnellzugriff: Screenreader lesen die sichtbare Beschriftung.** Das Suchfeld im Kopf heißt für Screenreader jetzt wie sein sichtbarer Text „Seite oder Aktion suchen …“ statt „Schnellzugriff öffnen“; die Barrierefreiheitsprüfung meldete die Abweichung auf jeder Seite.

- **Benachrichtigungsregeln: verständliche Beschreibungen.** Die mitgelieferten Standardregeln unter Administration → Benachrichtigungsregeln zeigen eine kurze Beschreibung in der Sprache des Nutzers statt einer englischen Entwicklernotiz mit Anforderungs-ID; selbst angelegte oder umbeschriebene Regeln behalten ihren eigenen Text (REQ-NOTIF-007).

- **Raffinerieauftrag: Felder überlappen nicht mehr.** Beim Anlegen und Bearbeiten verdeckt „Jetzt“ das Uhrzeitfeld nicht mehr, und Start, Dauer, Fertig am sowie die Materialzeile behalten ihren Abstand; ist das Formular zu schmal, brechen die Felder um. Die Auf-/Ab-Pfeile eines Zahlenfelds stehen app-weit mit Abstand zur Zahl (REQ-UI-028).

- **Touch: größere Zeilenknöpfe und sichtbar scrollende Tab-Leisten.** Auf Telefon und Tablet sind kleine Zeilen- und Symbolknöpfe (z. B. Bestätigen/Ablehnen bei Bankanträgen, Bearbeiten/Löschen, Einlagern, Spenden) und die „?"-Hinweise mindestens 44 px groß; auf dem Desktop bleiben sie kompakt. Tab-Leisten, die nicht ganz ins Bild passen, blenden die abgeschnittene Kante aus, bis ans Ende gescrollt ist (REQ-UI-009).

## [v1.18.0](https://github.com/krt-profit/basetool/releases/tag/v1.18.0) - 2026-10-18

### Added

- **Lager: Komponententyp, Größe und Grad am Item.** In „Mein Lager", im Globalen Lager und in der Item-Übersicht zeigt eine Schiffskomponente ihren Typ („Schild", „Kühler", „Quantenantrieb", …) statt „Schiffskomponente" und daneben Größe und Grad, z. B. `S1 · A`. Lackierungen und Flair zeigen weiterhin nur ihre Kategorie; `InventoryGameItemReferenceDto` liefert dafür `componentType`, `size` und `grade` (REQ-INV-061).

- **Lager: Komponentenklasse als farbiger Chip.** Neben Größe und Grad zeigt eine Schiffskomponente ihre Klasse aus dem SC Wiki (Militär, Zivil, Industrie, Stealth, Wettkampf) in der Farbe des Designsystems, z. B. `FR-66 [SCHILD] [S1 · A] [MILITÄR]`; die Werte erscheinen nach dem nächsten Wiki-Item-Sync. Der Sync überschreibt Größe, Grad und Klasse nicht mehr mit leeren Werten; eine unbekannte Klasse meldet `basetool_catalogue_item_class_unknown_total` (Migration V307, REQ-DATA-024, REQ-INV-062, ADR-0283).

- **Lager: nach Kategorie, Komponententyp, Größe und Grad filtern.** In der Item-Ansicht von „Mein Lager" und dem Globalen Lager bietet „Filter" vier neue Mehrfachauswahlen, z. B. „nur S2-Quantenantriebe, Grad A oder B"; angeboten werden nur Werte, die im Bestand vorkommen. Die Backend-Endpunkte `…/grouped` und `…/entry-ids` nehmen dafür `kinds`, `componentTypes`, `sizes` und `grades` an. Bei aktiven Filtern bietet auch die Item-Auswahl weiterhin alle Items im Bestand an (REQ-INV-063).

- **Lager: nach Komponentenklasse filtern.** Die Item-Ansicht von „Mein Lager" und dem Globalen Lager filtert zusätzlich nach Klasse (Militär, Zivil, Industrie, Stealth, Wettkampf), auch kombiniert, z. B. „militärische S2-Quantenantriebe"; Items ohne Klasse fallen dabei heraus. Neuer Backend-Parameter `itemClasses` (REQ-INV-063).

- **Item-Auswahl: Größe, Grad und Klasse.** Beim Einbuchen ins Lager und beim Anlegen eines Auftrags zeigt die Item-Suche eine Schiffskomponente als z. B. `FR-66 · S1 · A · Militär`, damit gleichnamige Varianten unterscheidbar sind; andere Items zeigen weiter nur ihren Namen. Dasselbe Label tragen beim Bearbeiten eines Item-Auftrags die bestehenden Zeilen und die vorgeschlagenen Unterbaugruppen. Die Auftragszeilen des Backends (`GameItemReferenceDto`) liefern dafür `componentType`, `size`, `grade` und `itemClass`, die Frontend-Endpunkte `label` (REQ-INV-064).

- **Aufträge: Komponententyp, Größe, Grad und Klasse am Item.** In der Item-Tabelle eines Item-Auftrags, bei der Item-Übergabe samt Verlauf und in der Itemsammelübersicht zeigt eine Schiffskomponente dieselben Chips wie das Lager, z. B. `FR-66 [SCHILD] [S1 · A] [MILITÄR]`; andere Items zeigen ihre Kategorie (REQ-ORDERS-045).

- **Materialbörse und Bedarf & Spenden: Komponententyp, Größe, Grad und Klasse am Item.** Item-Angebote und -Gesuche sowie Bedarfe und Spenden für ein Item zeigen dieselben Chips wie das Lager, z. B. `FR-66 [SCHILD] [S1 · A] [MILITÄR]`. Die Backend-DTOs der Börse liefern dafür ein neues Feld `gameItem`; bei Bedarf und Spenden trägt `gameItem` jetzt Kategorie, Typ, Größe, Grad und Klasse (REQ-MARKET-023, REQ-SUP-022).

- **Exchange: Komponentendaten für verbundene Anwendungen.** Lose in `/me/stock` und `/org-stock` sowie Item-Zeilen in `/me/org-demand` tragen für eine Schiffskomponente das optionale Feld `component` mit `componentType`, `size`, `grade` und `itemClass` als stabile Codes, damit Anwendungen wie VerseKit dieselben Chips zeigen wie das Basetool. Ohne neuen Scope; neues Schema `component.schema.json` (REQ-XCH-049).

- **Exchange: Logistiker-Kennzeichen je Einheit.** Jede Einheit in `units` von `GET /exchange/v1/org-stock` trägt `logistician`, ob das Mitglied dort Logistiker ist. Verbundene Anwendungen wie VerseKit müssen die Einheiten nicht mehr per `/org-stock/members` durchprobieren; die wiederkehrenden `403`-Warnungen im Backend-Log entfallen damit (REQ-XCH-042).

- **Schnellzugriff: mehr Seiten, mehr Aktionen, tolerantere Suche.** `Strg`/`⌘` + `K` findet jetzt auch Reiter-Seiten wie „Mein Lager“, „Globales Lager“, „Hangar der Org-Einheit“ sowie – wenn du sie sehen darfst – die Reiter von „Bedarf & Spenden“ und „Ankauf“, und bietet die Aktionen „Neue Mission anlegen“, „Neuen Raffinerieauftrag anlegen“, „In mein Lager einbuchen“, „Ins globale Lager einbuchen“ (Logistiker), „Handbuch öffnen“, Sprachwechsel und „Administration öffnen“ (Admins). Menüfilter und Schnellzugriff finden „ü“ auch als „ue“ und hören auf Suchbegriffe („Schiffe“ → Hangar); besuchte Rechtsseiten erscheinen unter „Zuletzt besucht“ (neuer Endpunkt `GET /quick-access/entries`, ADR-0282, REQ-UI-026).

### Changed

- **Aufträge: Bearbeiten verlangt die Version.** Eine Auftragsänderung mit Versionsfeld (Status, Blueprint-Zählweise, Bearbeiten, Bearbeiten als Auftraggeber) ohne `version` antwortet jetzt mit 409 statt eine gleichzeitige Änderung still zu überschreiben (REQ-ORDERS-046).

- **Missionen und Aufträge: Zugriff wird am geladenen Datensatz geprüft.** Ablauf, Teilnehmer, Einheiten, Crews und Co-Manager einer Mission sowie Auftragsänderungen prüft jetzt ein Edit-Modul pro Aggregat, auch für Aufrufe ohne HTTP-Anfrage; der Endpunkt prüft nur noch die Rolle. Eine unbekannte Mission oder ein unbekannter Auftrag antwortet dort mit 404 statt 403 (REQ-SEC-085, ADR-0287).

### Fixed

- **Komponenten-Angaben auf Handy und Tablet.** Im Lager stehen die Spalte „Bestand" und lange Item-Namen wieder vollständig da, statt abgeschnitten oder aus dem Bild geschoben zu werden; in Auftrag, Spendenliste und Item-Auswahl brechen Name, Typ, Größe und Klasse sauber um, die Auswahlliste bleibt lesbar (Frontend, REQ-UI-009).

- **Lager: Filter-Auswahllisten und „Alle zurücksetzen".** Eine offene Auswahlliste (Typ, Größe, Klasse) überdeckt die Felder darunter nicht mehr, sondern schiebt sie nach unten. „Alle zurücksetzen" zeigt danach zuverlässig wieder alle Gegenstände statt einer älteren, noch gefilterten Antwort (Frontend).

- **Handy und Tablet: Checkboxen, Eingabefelder und schwebende Elemente.** Checkboxen und Radio-Buttons bleiben auf Touch-Geräten kleine Kästchen statt hoher Balken, das Label ist die 44-px-Tippfläche; Schalter behalten ihre Form. Eingabefelder sind dort mindestens 16 px groß, damit iOS beim Antippen nicht mehr hineinzoomt; Toast und „Aktualisierungen verfügbar" liegen über statt auf der Tab-Leiste (Frontend, REQ-UI-009).

- **Tablet im Querformat voll bedienbar.** Auf Touch-Geräten gelten die 44-px-Tippflächen und die 16-px-Eingabefelder jetzt unabhängig von der Breite, also auch auf einem quer gehaltenen iPad (Frontend, REQ-UI-009).

- **Installierte App (PWA) auf iPhone und iPad.** Tab-Leiste, Kopfzeile, Menü und Footer halten Abstand zu Home-Indikator und Notch; Dialoge passen auch bei eingeblendeter Browserleiste auf den Bildschirm; auch auf der Anmeldeseite zoomt iOS beim Antippen der Felder nicht mehr (Frontend, Keycloak-Theme, REQ-UI-020).

- **Kleine Bildschirme: Umbrüche und Überlappungen.** Segment-Umschalter (Einsatz-Status, Raffinerie-Ansichten) brechen auf dem Handy in Reihen um, statt dass sich Beschriftungen überlagern; Dialog-Titel lassen den Schließen-Knopf in der Zeile; Suchfelder in Filterleisten werden nicht mehr gequetscht; eine scrollende Tab-Leiste zeigt den aktiven Tab. In Listen-Karten steht kein Trennpunkt mehr am Zeilenende, und Statusbalken (Raffinerie „abholbereit") laufen am Kartenrand statt über den Text (Frontend, REQ-UI-009).

- **Lesbarkeit auf Handy und Tablet.** Terminal- und Materialnamen in der Preis-Übersicht brechen auf zwei Zeilen um statt abgeschnitten zu werden; Kennzahlen stehen auf dem Handy zu zweit nebeneinander; Abschnittsüberschriften sind kleiner als der Seitentitel; der Star-Citizen-Hinweis, die Profil-Kachel und die Benachrichtigungs-Einstellungen umbrechen sauber; Schiffsnamen im Hangar werden nicht mehr abgeschnitten; Formulare in schmalen Dialogen sind einspaltig; der Hinweis „Strg+Klick“ entfällt auf Touch-Geräten; Konto-Typ-Chips, Trennpunkte, Kommas und Anzahl-Angaben brechen nicht mehr einzeln um; Audit-Log-Details sind auf Touch-Geräten vollständig lesbar (Frontend, REQ-UI-009).

- **Exchange: `share` nimmt den ganzen persönlichen Anteil.** Eine verbundene Anwendung kann jetzt alles teilen, was `split.personal` zeigt: Nach dem persönlichen Bestand nimmt `share` auch geteilten Bestand ohne Einheit, statt mit `INSUFFICIENT_STOCK` abzulehnen. Dieser Teil wird als Pool-Wechsel auditiert (REQ-INV-060, REQ-XCH-016).

- **Exchange: Bestätigungslink bleibt bei erneut gesendeter Massenänderung gültig.** Sendet eine verbundene Anwendung einen zur Bestätigung zurückgehaltenen Änderungssatz unverändert erneut, solange er noch wartet, antwortet das Gateway mit demselben `confirmationUrl`, statt ihn neu abzulegen und den Link ungültig zu machen, den das Mitglied gerade bekommen hat. Solche Wiederholungen zählen in der neuen Metrik `basetool_ingest_exchange_mass_changes_repeated_total` mit Alarm `ExchangeHeldBatchResent`, `ExchangeGuardStorm` zählt nur noch verschiedene zurückgehaltene Änderungssätze (Ingest, ADR-0281, REQ-XCH-021).

## [v1.17.0](https://github.com/krt-profit/basetool/releases/tag/v1.17.0) - 2026-10-17

### Added

- **Exchange: Bestand aus einer Einheit zurücknehmen.** Mit der neuen Operation `unshare` auf `POST /exchange/v1/me/stock/changes` holt eine verbundene Anwendung einen Teil des eigenen geteilten Bestands eines Postens aus dem Pool einer Einheit zurück ins persönliche Lager, auch aus einer Einheit, die das Mitglied verlassen hat; Bestände anderer Mitglieder bleiben unberührt. Reservierter Bestand bleibt im Pool, die Umbuchung ist wie im Web auditiert und über „Verbundene Anwendungen“ rückgängig zu machen (Migration `V306`, ADR-0278, REQ-XCH-016).

- **Exchange: Bestand an eine Einheit geben.** Eine verbundene Anwendung kann mit der neuen Operation `share` auf `POST /exchange/v1/me/stock/changes` einen Teil des persönlichen Bestands eines Postens in den Pool einer Einheit geben, in der das Mitglied direkt Mitglied ist; es bleibt Halter. Die Einheit wird immer ausdrücklich genannt, die Umbuchung ist wie im Web auditiert und über „Verbundene Anwendungen“ rückgängig zu machen (Migration `V305`, ADR-0278, REQ-XCH-016).

- **Exchange: Aufteilung eines Lagerpostens.** Jeder Posten von `GET /exchange/v1/me/stock` trägt jetzt `split`: wie viel davon persönlich ist und wie viel das Mitglied selbst in welchem Einheiten-Pool hält, auch in einer verlassenen Einheit. Eine Umbuchung zwischen persönlich und geteilt erscheint damit im Änderungs-Feed, Schlüssel und Gesamtmenge bleiben gleich (Migration `V304`, REQ-XCH-016).

- **Audit: Änderung des Mitgliedsrangs wird protokolliert.** Ändert ein Admin den Rang 1–20 eines Mitglieds, schreibt das Audit-Log unter „Rollen & Mitglieder“ das Ereignis „Mitgliedsrang geändert“ mit altem und neuem Rang; ein unveränderter Rang erzeugt keinen Eintrag (REQ-AUDIT-001, REQ-ROLE-007).

- **Profitberechnung: Sortieren per Spaltenkopf.** Material, je SCU, Marge, Kapital und Max Profit sortieren per Klick auf den Spaltenkopf, ein zweiter Klick dreht die Reihenfolge um – auch auf dem Handy über eine Leiste über der Liste. Die Platzziffer bleibt der Rang nach Max Profit; die Sortierung bleibt bei einer neuen Berechnung erhalten und wird pro Browser gemerkt (REQ-UI-030).

- **Material-Detailseite: UEX-Stand je Preis.** Die Terminal-Tabelle zeigt in der neuen Spalte „UEX-Stand“, wann UEX den Preis des Terminals zuletzt aktualisiert hat; Preise, die älter als sieben Tage sind, sind als veraltet markiert. Die Kachel „Aktualisiert“ heißt jetzt „Letzter UEX-Sync“; `GET /api/v1/materials/{id}/prices` liefert dafür `uexUpdatedAt` (REQ-UI-015).

- **Preis-Übersicht: Filter „Nur mit Einkaufsmöglichkeit".** Unter „Filter" blendet er alle Materialien aus, die an keinem angezeigten Terminal gekauft werden können; leere Kategorien entfallen. Der Filter erscheint als entfernbarer Chip und wird pro Browser gemerkt (REQ-UI-014, REQ-UI-016).

- **Testsystem im Footer erkennbar.** Auf dem Testsystem zeigt der Footer jeder Seite ein gelbes „Testsystem"-Schild, damit niemand dort versehentlich echte Arbeit erledigt; Produktion bleibt unverändert. Geschaltet über die neue Umgebungsvariable `APP_INSTANCE_TEST_SYSTEM` (Frontend, REQ-UI-029).

- **Testsystem: Testdaten für die Einweisung per Skript.** `scripts/seed-briefing.py` legt über die API Testkonten (Präsentation und Teilnehmer mit Ausgabeliste), Org-Struktur und Daten in allen Bereichen an; `scripts/testing-reset.sh` leert danach die Basetool-Datenbank des Testsystems. Beides verweigert Produktion; der Seed meldet sich über den neuen, nur im Testsystem angelegten Keycloak-Client `basetool-seed` an (`provision-keycloak-realm.py --seed-client`, REQ-OPS-050, ADR-0279).

### Changed

- **Lager: die Markierung „gestohlen" ist standardmäßig freigeschaltet.** `APP_INVENTORY_STOLEN_MARKING_ENABLED` steht jetzt auf `true`; Mitglieder können Bestand als gestohlen einbuchen, markieren und die Markierung aufheben, ohne dass der Host den Schalter setzen muss. `false` schaltet es weiterhin ab (REQ-INV-053).

- **Datenschutzerklärung: der Abschnitt zur Android-App entfällt.** Die eingestellte App wird nicht mehr beschrieben, und GitHub ist nicht mehr als Empfänger genannt; das Verarbeitungsverzeichnis, die Empfängerliste und die Liste der zugelassenen Clients sind entsprechend angepasst (ADR-0268).

- **Betrieb: die `APP_ANDROID_*_OVERRIDE`-Variablen sind auch aus der Konfiguration entfernt.** `.env.example`, `docker-compose.yml` und die `env.d`-Vorlage des Backends reichen sie nicht mehr weiter; eine verbliebene Zeile in der Host-`.env` wirkt nicht und kann gelöscht werden (ADR-0268).

- **Preis-Übersicht: besser lesbare Filterleiste.** Die Dropdowns „Materialien" und „System" sowie der Button „Filter" haben jetzt Füllung und sichtbaren Rand nach dem Design-System; eine eingeschränkte Auswahl ist orange markiert, „Filter" zeigt die Zahl aktiver Filter (REQ-UI-014).

- **Materialdetail: Sortieren über die Spaltenköpfe.** Die Tabelle „Preise und Terminals" sortiert per Klick auf Terminal, Ort, Verkauf oder Einkauf; ein zweiter Klick dreht die Richtung um – auch auf dem Handy über eine Leiste über der Liste. Der Umschalter „Verkauf · Einkauf" entfällt, Standard bleibt „Verkauf, höchster zuerst" (REQ-UI-015, REQ-UI-030).

- **Monitoring: CSP-Verstöße nennen ihre Ursache.** Der Fehler-Beacon meldet bei einem `trusted-types`-Verstoß den versuchten Policy-Namen und bei jedem CSP-Verstoß, ob der Code von der eigenen Seite, einer Browser-Erweiterung oder anderswoher stammt; `basetool_client_csp_violation_total` trägt dafür das Label `code_origin` (Dashboard 07, Panel 85). Grundlage für die Trusted-Types-Umstellung auf `enforce` (REQ-SEC-064, REQ-FE-022).

- **Benachrichtigungs-Push ohne Inhalt.** Das SSE-Ereignis `notification` trägt wieder nur „etwas hat sich geändert“ statt Typ, Entität und Textparametern, und ein Ereignis löst pro Empfänger genau einen Push aus. Für Mitglieder ändert sich nichts: Glocke und Zähler aktualisieren wie bisher (ADR-0273, REQ-NOTIF-010/021).

- **Live-Sync: die App-Brücke im Backend ist weg.** `GET /api/v1/live-sync/stream` und `POST /api/v1/live-sync/changed` sind entfernt; Live-Sync zwischen Browsern läuft wie vor der App allein über `/ws/sync` im Frontend. Schreibzugriffe über die Exchange-API und aus dem Hangar melden offenen Seiten weiterhin, dass sich etwas geändert hat – an dieser Stelle ändert sich für Mitglieder nichts (ADR-0274, REQ-FE-010, REQ-XCH-013).

- **Das Audit-Log bleibt für App-Einträge lesbar.** Der Client-Filter im Audit-Log führt `basetool-android` weiter als „Android-App (eingestellt)“, damit alte Einträge zuordenbar bleiben; neue Einträge kann dieser Client nicht mehr erzeugen (REQ-OBS-018).

- **Einsätze: `POST /api/v1/missions/{id}/participants/by-id` ist entfernt.** Der Endpunkt gab es nur für die eingestellte Android-App und hatte keinen Aufrufer mehr; Teilnehmer fügt die Einsatzleitung weiter über die Einsatzseite hinzu (ADR-0268, REQ-MISSION-020).

- **Backend: keine Feldinjektion mehr.** `UserMapper`, `MissionMapper` und `InventoryItemMapper` erhalten ihre Abhängigkeiten über paketinterne `@Autowired`-Setter statt über Felder; die neue ArchUnit-Regel `noFieldIsAutowired` lässt kein `@Autowired`-Feld mehr zu (REQ-SEC-003). Kein Verhaltensunterschied.

### Fixed

- **Hangar-Import bei mehreren Org-Einheiten.** „Schiffsliste importieren" brach mit „Einige Felder sind ungültig" ab, wenn man mehreren Einheiten angehört und keine Einheit in der Seitenleiste gewählt ist. Die Schiffe landen jetzt in der aktiven Einheit, sonst ohne Einheit und lassen sich mit „Einheit ändern" zuordnen (Backend, REQ-HANGAR-014).

- **Fehler beim Speichern: richtige Meldung und erneute Anmeldung.** 53 AJAX-Aktionen (Lager, Aufträge, Raffinerie, Missionen, Benachrichtigungen, Mitglieder, Profil, Organigramm, Admin-Stammdaten u. a.) fangen Fehler nicht mehr selbst als pauschalen 500/502 ab: Konflikte wie „gleichzeitig geändert" (409) behalten ihren Status und ihre Meldung, und eine abgelaufene Anmeldung führt wieder zur Keycloak-Anmeldung statt zu einem Fehler-Toast (Frontend, REQ-FE-036).

- **Abgelaufene Anmeldung beim Seitenaufruf.** Seiten, deren Abschnitte einzeln nachladen (Startseite, Lager, Aufträge, Raffinerie, Missionen, Bank, Blueprints, Admin-Seiten u. a.), leiten bei abgelaufener Anmeldung wieder zur Keycloak-Anmeldung weiter, statt die Seite mit Fehlerhinweisen in jedem Abschnitt anzuzeigen (Frontend, REQ-FE-036).

- **Einsatz-Detailseite: nicht geladene Auswahllisten werden gemeldet.** Schlägt das Laden einer Auswahlliste (Jobtypen, Crew-Funktionen, Organisationseinheiten, Frequenz- oder Schiffstypen, Schiffe für Einheiten) fehl, nennt ein Hinweis über den Tabs die betroffenen Listen, statt die Auswahl stillschweigend leer zu lassen; das Frontend protokolliert jeden Fehlschlag als WARN. Die Listen laden jetzt parallel (Frontend, REQ-MISSION-030).

- **Frontend: Hostname-Prüfung zum Backend standardmäßig an.** Ohne gesetztes `INTERNAL_TLS_VERIFY_HOSTNAME` prüft das Webtool den Namen im Backend-Zertifikat jetzt wie der Ingest-Gateway, statt die Prüfung stillschweigend auszulassen; Compose und Quadlet setzten `true` bereits, `dev`/`test` bleiben unverändert (Frontend-Konfiguration, REQ-SEC-070).

- **Mitglied bearbeiten: Rang passt nicht zur Officer-Rolle.** Ein Rang außerhalb des Bereichs der Keycloak-Rolle (Officer 1–12, Mitglieder 13–20) wird nicht mehr als „ungültiges Argument“ abgelehnt, sondern am Rang-Feld mit dem Hinweis, welche Rolle das Mitglied noch hat und dass sie zuerst in Keycloak geändert werden muss; unter dem Rang steht der erlaubte Bereich. Neuer API-Fehlercode `RANK_OUTSIDE_ROLE_RANGE` (REQ-ROLE-007, ADR-0264).

- **Lager-Übersicht: Umschalter „Globales Lager | Mein Lager“ ohne Leerraum.** Die Segmente sind wieder genau so breit wie ihre Beschriftung; die Kopfzeilen-Navigation vererbte ihren Abstand an jeden Segment-Umschalter, der als `<nav>` gesetzt ist (Design-System-CSS, REQ-UI-028).

- **Verbundene Anwendungen (Admin): Layout.** Die Tabelle der registrierten Anwendungen passt wieder in die Seitenbreite, statt seitlich zu scrollen, und die Berechtigungs-Checkboxen im Formular sind bei langen Bezeichnungen alle gleich groß (REQ-XCH-003).

- **Verbundene Anwendungen (Admin): Bestätigungen benennen ihre Aktion.** Die Bestätigungsdialoge der Seite beschriften ihren Knopf mit „Erweitern", „Sperren", „Ein-/Ausschalten" bzw. „Zurücknehmen" statt mit „Löschen", obwohl nichts gelöscht wird (REQ-XCH-003).

- **Build: Build ohne erreichbares `git` scheitert nicht mehr.** Lief der Frontend-Build dort, wo kein `git` auf dem `PATH` liegt – etwa in einem schlanken Container –, verwarf Gradle den Konfigurations-Cache und beendete den Build mit Fehler, obwohl jeder Task durchlief; weder das Abfangen des Fehlers noch `-PappVersion` half. Der Build fragt `git describe` jetzt nur noch, wenn ein Git-Checkout und ein `git`-Programm vorhanden sind, und nimmt sonst die Projektversion (REQ-OPS-021).

### Security

- **Die REST-API des Backends ist nicht mehr aus dem Internet erreichbar.** Der Vhost `api.profit-base.online` der eingestellten Android-App ist samt Netzwerk `net-proxy-api` entfernt; das Ingest-Gateway ist jetzt die einzige öffentliche API. `EDGE_HOST_API` entfällt aus `.env`, `ACME_HOSTS` verliert den Namen, und die nächste Zertifikatserneuerung stellt ein Zertifikat mit drei Namen aus (ADR-0268).

- **Neuer Alarm `PublicApiHostResolvesAgain`.** Er schlägt an, wenn `api.profit-base.online` wieder auflöst; der tägliche `edge-deny-probe`-Workflow prüft zusätzlich von außen, dass die Backend-Ports 11261/11271 zu sind und kein Vhost `/api/v1/**` beantwortet (REQ-OBS-012).

- **Das Backend nimmt Token nur noch von bekannten Clients an.** Ein Zugriff auf `/api/v1` wird abgewiesen, wenn der Token nicht von `basetool-frontend` oder `basetool-ingest-gateway` ausgestellt wurde (Claim `azp`); ein neuer Realm-Client erhält damit nicht mehr automatisch API-Zugriff. Fehlt die Liste unter `prod`, startet das Backend nicht. Die neue Variable `IRI_BACKEND_ACCEPTED_CLIENT_IDS` ist optional und nur bei umbenannten Realm-Clients zu setzen (ADR-0270, REQ-SEC-024).

- **CSRF und CORS sind auf der Backend-Kette abgeschaltet.** Die Kette nimmt ausschließlich einen Bearer-JWT an und legt keine Session an, deshalb schützt CSRF dort nichts; ein neuer Test hält genau das fest, statt wie bisher eine Pfadliste zu pinnen. `app.cors.allowed-origin-patterns` entfällt. Der Prometheus-Scrape-Pfad bleibt unverändert (ADR-0271, REQ-SEC-044).

- **Weitergeleitete Client-Adressen werden nur noch den eigenen Netzen geglaubt.** `app.rate-limit.trusted-proxies` nennt das Frontend- und das Ingest-Netz statt des ganzen Container-Adressraums, und Springs `ForwardedHeaderFilter` ist nicht mehr registriert. Ein Nachbar-Container kann damit nicht mehr behaupten, für ein beliebiges Mitglied zu sprechen (ADR-0272, REQ-SEC-011).

- **Die Android-only-Fläche der API ist entfernt.** Es gibt kein `GET /api/v1/app/version-policy`, keine `app.android.version-policy.*`-Konfiguration und keine `410 APP_UPDATE_REQUIRED`-Antwort mehr; ein alter Pfad antwortet wie jeder unbekannte Pfad mit `404`. Die anonyme Fläche des Backends schrumpft damit auf `GET /api/v1/terms/document`, Health, `/internal/**` und `/error`. Entfallen sind außerdem die Variablen `APP_ANDROID_*_OVERRIDE`, der Alarm `AndroidVersionPolicyOverrideActive` und `docker-compose.android.yml` (ADR-0269, REQ-API-020/021, REQ-SEC-037).

- **App Link und Keycloak-Client der Android-App sind entfernt.** `/.well-known/assetlinks.json`, `/app/callback` und `/app/link-help` gibt es nicht mehr, ebenso den Client `basetool-android`; der Realm-Provisioner löscht ihn samt DPoP-Policy und -Profil, wo sie noch existieren. Die Variablen `APP_ANDROID_PACKAGE_NAME` und `APP_ANDROID_CERT_FINGERPRINTS` entfallen (ADR-0268, ADR-0202, REQ-SEC-030/035/038).

- **Management-Ports: Metriken nur noch mit Scrape-Zugang.** Auf den Management-Ports von Backend, Frontend und Ingest bleibt nur `/actuator/health` offen; `prometheus`, `info` und `loggers` verlangen den Basic-Auth-Zugang `MONITORING_SCRAPE_USER`/`MONITORING_SCRAPE_PASSWORD` und sind ohne ihn gesperrt. Vorher konnte jeder Nachbar-Container im selben Netz die Metriken lesen. Prometheus sendet `scrape_password`, das deshalb zu `MONITORING_SCRAPE_PASSWORD` passen muss (Benutzer `monitoring`) (REQ-OBS-005, ADR-0265).

## [v1.16.5](https://github.com/krt-profit/basetool/releases/tag/v1.16.5) - 2026-10-17

### Added

- **Datenaustausch: gemeinsamer Lagerbestand der eigenen Einheiten.** Verbundene Anwendungen mit der neuen Berechtigung `exchange.orgstock.read` lesen über `GET /exchange/v1/org-stock` den gemeinsamen Lagerbestand jeder Einheit, der das Mitglied direkt angehört – je Einheit summiert, ohne Namen, mit den für Aufträge und Missionen reservierten Mengen. Einwilligungsseite, „Verbundene Anwendungen" und Datenschutzerklärung nennen die Berechtigung (REQ-XCH-042, ADR-0257, Migration V295).

- **Datenaustausch: Änderungs-Feed für den Einheitsbestand.** Eine Anwendung liest nach dem ersten Abruf nur noch die geänderten Bestände der eigenen Einheiten statt jedes Mal alles neu; Umbuchungen zwischen persönlich und gemeinsam, ein Wechsel der Einheit und Reservierungen erscheinen darin, Bestände fremder Einheiten nicht (REQ-XCH-042, Migration V296).

- **Datenaustausch: Ein- und Ausbuchen für Logistiker.** Mit der neuen Berechtigung `exchange.orgstock.write` bucht ein Logistiker einer Einheit über eine verbundene Anwendung Bestand für ein Mitglied der Einheit in deren gemeinsames Lager ein und Einträge daraus aus – mit denselben Regeln, Benachrichtigungen und Lager-Protokolleinträgen wie im Web; die Mitgliederliste dafür lässt Mitglieder aus, die ihren Namen zurückhalten. Jede Buchung zählt zum Tageskontingent der Anwendung (REQ-XCH-045, Migration V298).

- **Datenaustausch: Verkaufen, Umbuchen, Notiz und „gestohlen" für Logistiker.** Ein Logistiker einer Einheit verkauft über eine verbundene Anwendung Einträge des gemeinsamen Lagers (Missionsanteile am Erlös wie im Web), bucht sie an einen anderen Ort oder an ein Mitglied einer anderen seiner Logistiker-Einheiten um und ändert Notiz und „gestohlen" – mit den Regeln, Benachrichtigungen und Lager-Protokolleinträgen des Webs (REQ-XCH-045, Migration V299).

- **Datenaustausch: Reservierungen für Logistiker.** Ein Logistiker einer Einheit reserviert über eine verbundene Anwendung Teile gemeinsamer Einträge für Aufträge und Missionen, ändert und entfernt Reservierungen – mit den Regeln und Lager-Protokolleinträgen des Webs. `GET /exchange/v1/org-stock/targets` liefert dafür die Aufträge und Missionen, die das Web zur Auswahl anbietet (REQ-XCH-045, Migration V301).

- **Datenaustausch: Rückgängig machen und Massenänderungs-Schutz für den Einheitsbestand.** Ein Logistiker macht unter „Verbundene Anwendungen" auch die Änderungen rückgängig, die seine Anwendung am gemeinsamen Lager vorgenommen hat; ein seither geänderter Eintrag bleibt und wird gemeldet. Die Rücknahme durch die Administration umfasst sie ebenfalls. Nimmt ein Stapel zu viel aus dem Lager einer Einheit, muss der Logistiker ihn im Browser bestätigen (REQ-XCH-046, Migration V302).

- **Lager: Pool wechseln.** Ein Logistiker zweier Einheiten verschiebt im Globalen Lager einen gemeinsamen Eintrag – ganz mit seinen Reservierungen oder eine Teilmenge aus dem freien Bestand – in das Lager einer anderen Einheit, der der Inhaber angehört; der Inhaber wird benachrichtigt. Verbundene Anwendungen können das mit der Op `move-pool` (REQ-INV-059, Migration V300).

- **Datenaustausch: Auftragsdetails für Logistiker.** Mit der neuen Berechtigung `exchange.demand.details` erhält ein Logistiker einer Einheit im Materialbedarf zusätzlich die offenen Aufträge dieser Einheit mit Nummer, Auftraggeber, Kommentar und offenen Positionen – nie, wer daran arbeitet. Für alle anderen bleibt der Bedarf anonym; die Datenschutzerklärung nennt die Berechtigung (REQ-XCH-047, Migration V303).

- **Datenaustausch: Einzeleinträge für Logistiker.** Mit der neuen Berechtigung `exchange.orgstock.details` sieht ein Logistiker einer Einheit im Einheitsbestand die einzelnen Einträge mit Halter, Notiz und Reservierungen; wer seinen Namen zurückhält, erscheint ohne Name und Notiz. Je Anwendung wird ein eigenes Pseudonym statt der Nutzer-ID übertragen (REQ-XCH-043, REQ-XCH-044, Migration V297).

- **Profil: Namen von verbundenen Anwendungen zurückhalten.** Der neue Schalter „Meinen Namen nicht an verbundene Anwendungen weitergeben" im Profil (standardmäßig aus) speichert in place, ist Teil des Datenexports und wird im Bereich „Verbundene Anwendungen" protokolliert; die Datenschutzerklärung nennt, welche Namen eine Anwendung erhält. Wirksam wird er mit dem Einheitsbestand für Logistiker (REQ-XCH-044, ADR-0257, Migration V294).

### Fixed

- **Lager: Ausbuchen und Umbuchen zeigen Einsätze mit Name und Datum.** Unter „Herkunft der Menge" stand bei einem Einsatz statt seines Namens dessen interne ID, vor allem nach einer gerade erst vorgenommenen Zuordnung. Jetzt erscheinen Name und geplantes Datum, ein nicht mehr auffindbarer Einsatz als „Unbekannter Einsatz" (REQ-INV-027).

- **Monitoring: SC-Wiki-Sync sprengt das `uri`-Limit nicht mehr.** Backend und Ingest bereinigen den `uri`-Tag ausgehender Anfragen schon beim Start; vorher legte der Laufzeit-Timer `http.client.requests.active` je Wiki-Seite oder Feed-Cursor einen neuen Tag-Wert an, bis Micrometer weitere Werte verwarf (REQ-OBS-006).

- **Passwort vergessen: klarer, was einzugeben ist.** Die Seite fragt nach E-Mail-Adresse oder Benutzername und erklärt, dass bei Discord-Konten der Discord-Benutzername gilt (nicht Server-Nickname oder Anzeigename), und zwar der von der ersten Anmeldung (Keycloak-Theme, REQ-SEC-082).

- **Anmeldung über Discord: Mitglieder kommen wieder ins Tool.** Seit dem Admin-OTP für Discord-Logins (13.10.) endete jede Discord-Anmeldung eines Nicht-Admins mit „Ungültiger Benutzername oder Passwort“. Der Post-Login-Flow erhält einen Pflichtschritt „Allow access“ vor dem Admin-OTP-Block; `scripts/harden-keycloak-realm.py` legt ihn an und meldet sein Fehlen (REQ-SEC-082).

## [v1.16.4](https://github.com/krt-profit/basetool/releases/tag/v1.16.4) - 2026-10-15

### Added

- **Hangar: Einheit eines Schiffs nachträglich ändern.** Die neue Zeilenaktion „Einheit ändern" in „Meine Schiffe" ordnet ein eigenes Schiff einer der eigenen Einheiten zu oder nimmt es mit „Keine Einheit" heraus, etwa ein Schiff, das eine verbundene Anwendung ohne Einheit angelegt hat. Jede Zeile zeigt ihre Einheit; der Bearbeiten-Dialog zeigt „Zuordnen zu" nicht mehr (REQ-HANGAR-009, ADR-0258, Migration V290).

- **Hangar: Einheit mehrerer Schiffe auf einmal ändern.** In „Meine Schiffe" lassen sich Schiffe per Checkbox markieren; die Auswahlleiste ordnet alle markierten Schiffe mit einer Aktion einer eigenen Einheit zu oder setzt „Keine Einheit". Schiffe, die schon dort sind, werden übersprungen; ein fremdes Schiff in der Auswahl bricht die ganze Aktion ab (REQ-HANGAR-010).

- **Admin: Hangar eines Mitglieds.** Die neue Seite `/admin/members/{id}/hangar`, verlinkt in „Mitglied bearbeiten", zeigt Admins die Schiffe eines Mitglieds und lässt sie dort hinzufügen, bearbeiten und löschen; das Mitglied wird über jede Änderung benachrichtigt (REQ-HANGAR-011).

- **Admin: Einheit der Schiffe eines Mitglieds ändern.** Im Hangar eines Mitglieds ordnen Admins ein Schiff per Zeilenaktion oder mehrere über die Auswahlleiste einer Einheit des Mitglieds zu oder setzen „Keine Einheit". Das Mitglied erhält eine Benachrichtigung, bei mehreren Schiffen eine Sammelmeldung (REQ-HANGAR-012, Migration V291).

- **Hangar: Einheiten-Tab und Admin-Hangar aktualisieren sich live.** Der Tab „Org-Einheit" zeigt neue, geänderte, gelöschte und in eine andere Einheit verschobene Schiffe ohne Neuladen, auch wenn eine verbundene Anwendung sie geschrieben hat. Änderungen im Admin-Hangar eines Mitglieds erscheinen sofort in dessen „Meine Schiffe" und umgekehrt (REQ-HANGAR-013, ADR-0260).

- **Datenaustausch: eigene Einheiten lesen.** Verbundene Anwendungen mit der neuen Berechtigung `exchange.orgunits.read` lesen über `GET /exchange/v1/me/org-units` die Einheiten, denen das Mitglied direkt angehört (Name, Kürzel, Art), etwa um sie zur Auswahl anzubieten. Einwilligungsseite, „Verbundene Anwendungen" und Datenschutzerklärung nennen die Berechtigung (REQ-XCH-048, Migration V292).

- **Datenaustausch: Schiffe nennen ihre Einheit.** Der Schiffs-Feed `GET /exchange/v1/me/ships` liefert je Schiff `orgUnit` (ID, Name, Kürzel, Art; fehlt ohne Einheit) und den Zähler `orgUnitVersion`. Ein Einheitenwechsel und das Umbenennen einer Einheit bringen die betroffenen Schiffe in den nächsten Abruf, damit Anwendungen keinen veralteten Namen behalten (REQ-XCH-017, Migration V293).

### Fixed

- **Datenaustausch: Anwendungen setzen die Einheit eines Schiffs.** Ein `upsert` in `POST /exchange/v1/me/ships/changes` kann mit `orgUnit` eine eigene Einheit oder `null` für keine wählen; zum Ändern sendet er `orgUnitVersion` mit. Ohne `orgUnit` bleibt alles wie bisher: Ein neues Schiff erhält die einzige Einheit des Mitglieds, ein bestehendes behält seine. Eine fremde Einheit (`ORG_UNIT_NOT_ALLOWED`) oder ein veralteter Zähler (`ORG_UNIT_VERSION_CONFLICT`) lehnt nur diese Operation ab (REQ-XCH-017).

- **Datenaustausch: Rückgängig stellt auch die Einheit eines Schiffs wieder her.** Hat eine Anwendung ein Schiff in eine andere Einheit verschoben oder gelöscht, bringt „Rückgängig" es in seine frühere Einheit zurück. Gehört das Mitglied dieser Einheit nicht mehr an, bleibt die aktuelle Einheit, ohne dass das Rückgängigmachen scheitert (REQ-XCH-022).

## [v1.16.3](https://github.com/krt-profit/basetool/releases/tag/v1.16.3) - 2026-10-14

### Fixed

- **Bedarf & Spenden: kompaktere Tabellen.** Die Zeilenaktionen („Spenden", Bearbeiten, „⋯") stehen auf Desktop nebeneinander statt untereinander, die Spaltenüberschriften bleiben beim Scrollen sichtbar, und ein „⋯"-Menü, das unten nicht mehr in Tabelle oder Fenster passt, klappt nach oben auf – das gilt für alle „⋯"-Menüs (REQ-SUP-021).

## [v1.16.2](https://github.com/krt-profit/basetool/releases/tag/v1.16.2) - 2026-10-14

### Added

- **Bedarf & Spenden (Beschaffung).** Einheiten, die Bedarf melden dürfen, veröffentlichen, was ihnen fehlt; Mitglieder sagen Materialspenden zu (auch direkt aus der eigenen Lagerzeile), die empfangende Einheit bestätigt sie ins Einheitenlager. Dazu Statistik pro Monat, drei Benachrichtigungen (Zusage, Erhalt, Ablehnung), Prüfprotokoll-Bereich „Bedarf & Spenden" und Verwaltungsseite `/admin/supply`; per Schalter `supply.enabled` standardmäßig aus (REQ-SUP-001…020, ADR-0252, ADR-0253, Migrationen V284–V286).

- **Ankauf (Handelsbeauftragte).** Handelsbeauftragte bestellen die Bereichsleiter und Bereichskoordinatoren der in der Verwaltung gewählten Bereiche (standardmäßig Profit); bestellte Handelsbeauftragte kaufen für freigegebene Bedarfe bei externen Partnern ein: Geschäft mit Risikoklasse, Mittel als Bankanträge (Vier-Augen-Prinzip, Monatslimit, Budgetdeckel), Lieferungen, die die Einheit annimmt und ins Einheitenlager bucht, Abrechnung mit Rückfluss des Restbetrags, Pause-Schalter, Monatsbericht mit CSV und Forumtext, acht Benachrichtigungen, Prüfprotokoll-Bereich „Ankauf" und Verwaltungsseite `/admin/purchasing`; per Schalter `purchasing.enabled` standardmäßig aus (REQ-PUR-001…028, ADR-0255, Migrationen V287–V289).

### Changed

- **Bank: Vier-Augen-Prinzip für jeden Buchungsantrag.** Wer einen Antrag gestellt hat, kann ihn weder freigeben noch bestätigen (409 `BANK_FOUR_EYES_REQUIRED`); eine zweite Person entscheidet. Ablehnen bleibt möglich, direkte Buchungen bleiben unverändert, Admins sind ausgenommen (REQ-BANK-062, ADR-0251).

- **Edge: kein 429 mehr auf Skripte, Schriften und Bilder beim schnellen Seitenwechsel.** Die statischen Dateien (`/js/`, `/css/`, `/fonts/`, `/images/`, `/logos/`) zählen jetzt in einem eigenen, großzügigen Limit (200 r/s, Burst 600), Seiten und API gelten 50 r/s mit Burst 150 statt 20/80; der Login-Token-Endpunkt bleibt unverändert begrenzt (REQ-SEC-023, ADR-0256).

### Fixed

- **Monitoring: SC-Wiki-Abrufe erzeugen keine `uri`-Tag-Flut mehr.** Der Einzelabruf von Items und Blueprints trug die UUID im Pfad, sodass `http.client.requests` des Backends pro Ressource einen neuen `uri`-Wert anlegte und das Limit von 100 mit einer Warnung riss; der Pfad ist jetzt eine URI-Vorlage (`/api/items/{id}`).

## [v1.16.1](https://github.com/krt-profit/basetool/releases/tag/v1.16.1) - 2026-10-13

### Changed

- **Datenauskunft: sprechende Dateinamen und lesbares JSON.** PDF und JSON heißen jetzt „Datenexport <Kontoname> <JJ-MM-TT>“ (auch beim Export durch einen Admin), und die JSON-Datei ist eingerückt statt einzeilig (REQ-SEC-058).

### Fixed

- **Verbundene Anwendungen: Karte nutzt die volle Breite.** Mit nur einer verbundenen Anwendung blieb die rechte Hälfte leer, weil das Raster leere Spalten reservierte; es klappt sie jetzt weg (`connected-apps.css`).

- **Datenschutzerklärung: Inhaltsverzeichnis ohne doppelte Kapitelnummern.** Die Kapitel zeigten „1. 1. Datenschutz auf einen Blick“, weil die Listennummerierung zusätzlich zur Nummer im Titel erschien; sie ist jetzt abgeschaltet (`legal.css`).

## [v1.16.0](https://github.com/krt-profit/basetool/releases/tag/v1.16.0) - 2026-10-13

### Added

- **Monitoring: CSP-Verstöße nach Direktive.** Neue Metrik `basetool_client_csp_violation_total{directive}` und Panel 85 im Betriebs-Dashboard; ein `ClientErrorSpike` für `csp_violation` nennt damit die verletzte Direktive, ohne dass der Logger auf Produktion angehoben werden muss.

- **Star-Citizen-Links: Kategorien lassen sich einklappen.** Standardmäßig sind alle offen; deine Auswahl bleibt lokal im Browser gespeichert.

- **Star-Citizen-Links: Lootmaster und VerseIntel.** Lootmaster (Crafting-Blueprints, Wikelo-Trades, Missionen) steht unter „Datenbanken & Crafting", VerseIntel (Wissensgraph zu Entwickleraussagen, Patch Notes und Bug-Reports) unter „Universum & Community".

- **Ablehnungen nennen ihren Grund im Log.** Die WARN-Zeile einer 422 `PRODUCTION_ALLOCATION` trägt jetzt, welche der fünf Prüfungen abgelehnt hat, samt Material-/Lagerzeilen-ID und Mengen (`reason`, `materialId`, `consumed`, …) als abfragbare Felder in Loki – nie den Request-Body. Die Antwort an den Client bleibt unverändert.

### Changed

- **Android-App: Update-Pflicht bis Build 19.** Der Server verlangt jetzt mindestens Build 20 (App v0.6.1) und meldet ihn als neueste Version; Builds bis 19 (v0.6.0 und älter) sehen den Update-Bildschirm. Build 19 scheitert beim Speichern von Auszahlungsart und Blaupausen-Freigabe mit einem Konflikt, Build 20 nicht.

- **Profil: Auszahlungsart und Blaupausen-Freigabe sind entkoppelt.** Beide Einstellungen liegen in eigenen Tabellen (Migration V283) mit eigener Version; Speichern der einen macht Profil, RSI-Handle und die andere Karte nicht mehr veraltet. Die alten Spalten bleiben bis zu einer späteren Version.

- **Lesbarere Bedienelemente (Design-System 2026-10).** Buttons, Eingabefelder, Auswahlen und Seitenzahlen haben eine Füllung und einen sichtbaren Rand (mindestens 3:1); Umschalter wie „Kommend / Vergangen / Alle“ oder „Globales / Mein Lager“ sind ein gemeinsames Segment-Element, Ein/Aus-Optionen ein Schalter; Listen-Seiten liegen mit Toolbar, Tabelle und Seitenzahlen auf einer Fläche, der Filter-Button zeigt aktive Filter mit eckigem Zähler.

### Fixed

- **Keycloak-Härtung: das Binden des Post-Login-Flows an Discord scheiterte.** `scripts/harden-keycloak-realm.py` schickte den Identity-Provider-Update ohne `providerId` (`Invalid identity provider id [null]`); Bindung, Rücknahme und „Configure OTP aktivieren" laufen jetzt im Merge-Modus, der Selbsttest bildet die Server-Regel nach (REQ-SEC-082).

- **Dialoge schließen sich nicht mehr beim Markieren per Ziehen.** Wer in einem Feld Text markiert und die Maustaste außerhalb des Dialogs loslässt, behält den Dialog offen (gilt für alle Dialoge, z. B. das Verkaufen im Lager).

- **Lager: der Verkaufsbetrag ist beim Öffnen leer.** Das Feld wurde mit dem Wert des vorherigen Verkaufs vorbefüllt; es wird bei jedem Öffnen des Ausbuchen-Dialogs geleert.

- **Mobil: Auswahlgruppen füllen wieder die Breite.** Die Variante `krt-segmented--block` (Umschalter über die volle Zeile, z. B. Rundungsmodus in den Systemeinstellungen) war seit dem Design-System-Update 2026-10 durch einen Tippfehler im Selektor wirkungslos; die Systemeinstellungen scrollten dadurch auf dem Handy seitwärts.

- **Mein Lager: die Tabelle scrollt am Desktop nicht mehr seitwärts.** Die Baumtabelle füllt wieder ihren Container; nur auf schmalen Bildschirmen (bis 1024 px) darf sie breiter als der Bildschirm sein.

- **Kachel-Raster: alle Kacheln sind gleich ausgerichtet.** In der Material-Übersicht (und anderen Kachel-Rastern) saßen alle Kacheln außer der ersten um 1 rem tiefer, weil die Regel für aufeinanderfolgende Karten auch im Raster griff.

- **Leitung: die Einheiten-Liste links ist einheitlich eingerückt.** Die Gruppen (Organisationsleitung, Bereiche, Staffeln, Spezialkommandos) saßen je nach Namenslänge unterschiedlich weit rechts; dasselbe Layout-Problem hatte das Inhaltsverzeichnis der Datenschutzerklärung.

- **Monitoring: zwei Fehlalarme.** `ExternalFetchErrors` zählt unvollständige SC-Wiki-Seitendurchläufe nicht mehr mit (neues Label `reason`, Wert `census`; sie haben je Lauf einen festen Sockel und lösten bei Neustart oder Upstream-Umbau aus). `SystemdUnitFailed` ignoriert `dnf-makecache.service`, das bei einem 5xx des Spiegelservers beim nächsten Lauf von selbst heilt.

## [v1.15.0](https://github.com/krt-profit/basetool/releases/tag/v1.15.0) - 2026-10-11

### Added

- **Deploy: veraltete Host-Skripte fallen auf.** Das Release bringt die Hashes der Host-Skripte mit (`host-scripts.sha256`); `deploy.sh` vergleicht sie bei jedem Tick (`basetool_host_scripts_drift`, Alarme `HostScriptDrift` und `HostScriptsCheckStale`) und verweigert ein Release, dessen Apply-Skripte (`deploy.sh`, `lib/`, `render-env-d.py`) auf dem Host andere sind, bevor sich etwas ändert. Notausgang: `--force` oder `IRI_REQUIRE_CURRENT_SCRIPTS=false`. Der Vergleich vor jeder Promotion ist jetzt Pflicht (`docs/deployment.md`).

### Changed

- **Nicht rückgängig zu machen: die Migration V282.** Sie löscht die abgelösten Qualitätsspalten `job_order_material.min_quality`, `job_order_item_material.quality_requirement` und `material_claim.quality_requirement` samt zugehöriger Indizes und Prüfregeln. Ein reiner Code-Rollback auf ein Release vor v1.14.0 ist danach nicht möglich; der Rückweg ist die Wiederherstellung des Backups, das unmittelbar vor der Promotion gezogen wird.

- **Android-App: Mindest- und neueste Version sind jetzt 19.** Mit dem gemeinsamen API-Schnitt erscheint die App v0.6.0 (versionCode 19); wer eine ältere App nutzt, wird mit dem Release zum Update aufgefordert und kann die App erst nach dem Update wieder benutzen (REQ-API-020).

- **REST-API, Welle 1 (nur Web, keine App-Änderung).** Die Administrations-Endpunkte liegen jetzt je Fachbereich unter `/api/v1/<bereich>/admin/**` (z. B. `/users/admin`, `/catalog/admin`, `/connected-apps/admin`), die Rollen unter `/api/v1/roles`, die Benachrichtigungsregeln unter `/api/v1/notifications/admin/rules`; ein einziges ADMIN-Gate steht vor allen Fachregeln. Das Duplikat `PUT /admin/users/{id}/attributes` und die beiden Ping-Endpunkte entfallen. Teil des gemeinsamen API-Schnitts (REQ-API-023).

- **REST-API, Welle 2 (Identität und Organisationseinheiten).** Mitgliedsbezogene Endpunkte wandern aus `/users` und `/me` zu ihrem Fachbereich (`/org-units/me/…`, `/blueprints/me/sharing`, `/missions/me/payout-preference`, `/announcements/{id}/read`, `/bank/members/search`); die Hierarchie liegt unter `/org-units`, die Leitungsansicht unter `/org-chart/leadership`, das Ändern und Löschen einer Kommandogruppe unter ihrer Staffel. Die alten App-Pfade antworten `410 APP_UPDATE_REQUIRED`; die App erscheint mit dem gemeinsamen API-Schnitt neu (versionCode 19).

- **REST-API, Welle 3 (Einsätze).** Die Einsatz-Endpunkte verlieren das Suffix `/slim`; die Einsatzsuche ist jetzt `GET /api/v1/missions?q=…` (der Parameter `query` heißt `q`). Finanzbuchungen werden unter `/api/v1/missions/{missionId}/finance-entries` angelegt, geändert und gelöscht, Lagerbestand und Raffinerieaufträge eines Einsatzes über `?missionId=` gelesen. `PUT /missions/{id}` und `POST /missions/{id}/participants/add` entfallen. Die alten App-Pfade antworten `410 APP_UPDATE_REQUIRED`; die App erscheint mit dem gemeinsamen API-Schnitt neu (versionCode 19).

- **REST-API, Welle 4 (Kartellbank).** Die Bank-Endpunkte für Offiziere, Leiter und Mitglieder wandern von `/api/v1/org-units/bank/…` nach `/api/v1/bank/org-units/…`; das Kontostandsziel der Bankmitarbeiter wird mit `PUT` statt `PATCH` gesetzt (`/api/v1/bank/accounts/{id}/balance-target`, gleicher Inhalt). Die alten App-Pfade antworten `410 APP_UPDATE_REQUIRED`; die App erscheint mit dem gemeinsamen API-Schnitt neu (versionCode 19).

- **REST-API, Welle 5 (Aufträge und Spielgegenstände).** Die beiden Gegenstandskataloge (`/orders/item-catalog` und `/inventory/item-catalog`) sind ein Katalog: `GET /api/v1/game-items` mit `q`, `orderable=true` für die bestellbaren Gegenstände und einer gemeinsamen Antwort (`id`, `name`, `manufacturer`, `kind`); er wird nur noch revalidiert statt als `no-store` ausgeliefert, die Rollen der beiden Vorgänger gelten unverändert. Blueprint-Liste und Materialableitung liegen unter `/game-items/{id}/blueprints` und `/blueprints/{id}/derivation`, die Lagerzuordnungen eines Auftrags unter `/orders/{id}/allocations[/{inventoryItemId}|/orphaned]`, die Raffinerie-Ausbeuten unter `/locations/{locationId}/refinery-yields`. Die alten App-Pfade antworten `410 APP_UPDATE_REQUIRED`; die App erscheint mit dem gemeinsamen API-Schnitt neu (versionCode 19).

- **REST-API, Welle 6 (der kleine Rest).** Die Ankündigung liegt unter `/api/v1/announcements/current` (Lesen mit `204`, wenn keine aktiv ist, Schreiben, Löschen und die Admin-Ansicht `…/admin`), die Materialgesuche der Materialbörse unter `/api/v1/material-exchange/requests/…`; das Zurückziehen eines Angebots über die Lagerzeile ist `POST /api/v1/material-exchange/offers/deactivate?inventoryItemId=`. Die Job-Alters-Schwellen liefert `GET /api/v1/orders/settings`, den Rundungsmodus der Raffinerie `GET /api/v1/refinery-orders/settings`; `GET /api/v1/settings/{key}` bleibt der Admin-Speicher dahinter. Raffinerie-Aufträge werden mit eigenen Anfrage-Objekten angelegt und geändert (ohne `id`, Besitzer, Gewinn und Staffel); für ein anderes Mitglied bestellt die Logistik über `POST /api/v1/refinery-orders/users/{userId}`. Der veraltete Fleetview-Import `POST /api/v1/hangar/import/fleetview` ist entfernt (im Web kommen Schiffslisten über `POST /api/v1/hangar/import/ships`, der Import-Knopf heißt jetzt „Schiffsliste importieren“; der eigene Fleetview-Import der Android-App entfällt mit Version 19), und mit ihm die Deprecation-Header-Mechanik. Alte Pfade antworten `410 APP_UPDATE_REQUIRED` (App) oder `404`; die neue Android-Version 19 ist Voraussetzung.

- **Einstellungen lesen nur noch Admins.** `GET /api/v1/settings` und `GET /api/v1/settings/{key}` (der rohe Einstellungsspeicher) verlangen die Rolle ADMIN wie das Schreiben; Mitglieder und die App lesen die Schwellen und den Rundungsmodus über `GET /api/v1/orders/settings` und `GET /api/v1/refinery-orders/settings` (REQ-SEC-083).

- **Einstellungsspeicher nicht zwischenspeicherbar.** Die Admin-Lesezugriffe auf `/api/v1/settings` antworten mit `Cache-Control: private, no-store`.

### Fixed

- **Einsatz: Mit-Manager hinzufügen zeigte einen Fehler, obwohl es klappte.** Das Frontend las die Antwortliste des Backends als Text und warf einen Dekodierungsfehler (HTTP 500 im Browser), obwohl der Manager bereits eingetragen war; die Antwort wird jetzt verworfen.

## [v1.14.0](https://github.com/krt-profit/basetool/releases/tag/v1.14.0) - 2026-10-10

### Added

- **Benachrichtigungen zu verbundenen Anwendungen.** Wer eine Anwendung verbunden hat, erfährt, wenn sie gesperrt oder wieder aktiv ist, eine neuere Version braucht, eine Fähigkeit verliert oder wenn der Austausch ganz abgeschaltet wird (REQ-XCH-040, -041, Migration V281, #2414).

- **Benachrichtigungen zu Hangar und Blueprints.** Wessen Schiff einem Einsatz zugeteilt wird, erfährt es; fällt ein gelöschtes Schiff aus einem geplanten Einsatz, hören die Einsatzleitung und der Verantwortliche der Einheit davon. Wer Ausgerüstet-Markierungen zurückgesetzt bekommt oder wessen Hangar oder Blueprints ein Admin ändert oder leert, wird benachrichtigt (REQ-HANGAR-005…008, Migration V280, #2414).

- **Benachrichtigungen zur Organisation.** Admins erfahren, wenn nach einer Leitungsänderung die OFFICER-Rolle eines Mitglieds nicht zu seinen Posten passt; die Leitung einer Einheit erfährt, wenn ein Mitglied ausgeschieden ist, und die des übergeordneten Bereichs, wenn dadurch ein Leitungsposten frei wird (REQ-ORG-029, -030, Migration V279, #2414).

- **Benachrichtigungen zur Bank.** Wer einen freigegebenen Antrag bestätigen kann, erfährt, dass er bereit ist; Bankmitarbeiter hören, wenn ihre Berechtigung auf ein Konto erteilt, geändert oder entzogen wird. Auszahlungen, Halterübertragungen und Direktbuchungen von Bankpersonal melden sich bei den Betroffenen (Konto-Verantwortliche), und die Bankleitung erfährt, wenn ein deaktivierter Halter noch Geld hält (REQ-BANK-057…060, Migration V278, #2414).

- **Benachrichtigungen zu Materialbörse und Lager.** Wer an einem Angebot Interesse angemeldet oder zugesagt hat, ein Gesuch zu beliefern, erfährt, wenn das Angebot nicht mehr verfügbar oder das Gesuch zurückgezogen ist; wessen Bestand jemand anderes ausbucht oder verkauft, wird benachrichtigt (REQ-MARKET-021, -022, REQ-INV-056, Migration V277, #2414).

- **Benachrichtigungen zur Raffinerie.** Der Besitzer erfährt, wenn ein Raffinerieauftrag fertig ist und abgeholt werden kann, und wenn jemand anderes den Auftrag ändert, storniert oder einlagert, auch auf wessen Lager die Ausbeute gebucht wurde (REQ-REFINERY-023, -024, Migrationen V275/V276, #2414).

- **Keycloak-Härtung als Skript.** `scripts/harden-keycloak-realm.py` setzt die Runbook-Schritte 2 (Passwort
  vergessen), 11 (OTP für Admins, auch über Discord) und 12 (Sitzungsfenster) trocken vorab prüfbar und mit
  Rücknahme um; die Sitzungsfenster stehen jetzt in `scripts/keycloak/session-windows.json`, die der Provisioner
  mitliest und neben `external-clients.json` auf den Host gehört. Alle offenen Schritte nur für den Betreiber:
  `docs/OWNER_STEPS_2026-10.md` (REQ-SEC-082).

- **Benachrichtigungen zu Aufträgen.** Wer einen Auftrag übernimmt, an den er übergeben wurde, erfährt es (Offiziere, Leads und Logistiker der neuen Einheit); die anfragende Einheit hört, wenn ihr Auftrag abgeschlossen, abgelehnt oder gelöscht wurde. Wer einem Auftrag zugewiesen wird, und wessen Materialzusage durch eine Änderung oder Rückstufung entfällt, wird benachrichtigt (REQ-ORDERS-041…044, Migration V274, #2414).

- **Benachrichtigungen zu Einsätzen und Operationen.** Teilnehmer erfahren, wenn ein Einsatz verschoben,
  abgesagt oder gelöscht wird, werden 24 Stunden und eine Stunde vorher erinnert und bekommen den offenen Check-in
  gemeldet; wer von jemand anderem hinzugefügt oder entfernt wird, erfährt es ebenso wie neue Verantwortliche und die
  Auszahlung einer Operation. Die Einsatzleitung hört, wenn ein Teilnehmer abspringt oder ein Einsatz nie beendet
  wurde, Einsatzmanager und Offiziere, wenn eine Operation abgeschlossen und die Auszahlung fällig ist. Neue
  Variable `APP_MISSIONS_NOTICES_OVERDUE_AFTER` (REQ-MISSION-021…029, Migrationen V272/V273, #2414).

- **Benachrichtigungen abbestellen.** Unter Profil → Benachrichtigungen schaltest du jede Art von
  Benachrichtigung einzeln ab; eine abbestellte Art landet weder im Posteingang noch in der App.
  Die Löschantrags-Hinweise und die Warnung vor einer neuen Anwendungsverbindung bleiben immer
  aktiv. Auch Teil des Datenexports (REQ-NOTIF-027, Migration V271, #2414).

- **Zeitgesteuerte Benachrichtigungen (Grundlage).** Ein Dienst im Minutentakt kann künftig
  Hinweise auslösen, hinter denen keine Nutzeraktion steht (Erinnerungen, abholbereite
  Raffinerieaufträge); er läuft nur auf einer Instanz und meldet sich im Monitoring (Alarm
  `NotificationTimedStale`). Neue Variablen `APP_NOTIFICATIONS_TIMED_ENABLED` und
  `APP_NOTIFICATIONS_TIMED_INTERVAL` (REQ-NOTIF-026, #2414). Der Dienst meldet höchstens 100
  Hinweise pro Lauf und nur noch Fälle der letzten 14 Tage (Einsatz nie beendet) bzw. 7 Tage
  (Raffinerieauftrag fertig), sodass Altbestand die Posteingänge nicht flutet; ein Rückstau wird über
  mehrere Läufe abgearbeitet.

- **Kein stiller Verlust von Benachrichtigungen.** Ein Ereignisschwall über die Warteschlange der
  Benachrichtigungen hinaus (etwa eine Admin-Massenaktion) wartet jetzt auf Platz statt Hinweise zu
  verwerfen. Neue Metriken `basetool_notification_created_total` und
  `basetool_notification_executor_rejected_total` mit den Alarmen `NotificationCreationFlood` und
  `NotificationExecutorRejected` (REQ-NOTIF-029).

- **Benachrichtigungsregeln erreichen Gruppen.** Der Regel-Editor bietet vier neue Empfängerarten
  (Einsatz-Teilnehmer, Einsatzleitung, Inhaber einer verbundenen Anwendung, Ereignis-Adressaten) und
  die Rolle „Einheitsleitung"; eine Nachricht lässt sich außerdem nur für einzelne Empfänger
  wegräumen (REQ-NOTIF-024/-025, #2414).

- **Benachrichtigungen räumen auf und folgen Änderungen.** Entschiedene Registrierungen und
  abgeschlossene, abgelehnte oder gelöschte Aufträge verschwinden aus allen Posteingängen. Ein
  geänderter Buchungsantrag ersetzt die alte Nachricht durch eine mit dem neuen Betrag. Neue
  Kontoverantwortliche erfahren davon samt wartender Freigaben, und offene Anträge wandern zu ihnen
  (REQ-NOTIF-018/-023, REQ-BANK-034/-056, Migration V269).

- **Benachrichtigung bei Lager-Umbuchungen auf ein anderes Mitglied.** Wer Bestand auf dich umbucht,
  löst eine Benachrichtigung mit Material, Qualität, Menge und Ort aus; bucht jemand anderes deinen
  Bestand weg (z. B. ein Logistiker), erfährt auch der bisherige Besitzer davon. Eine
  Sammel-Umbuchung erzeugt eine Nachricht pro Empfänger (REQ-INV-055, Migration V267).

- **Layout-Prüfung um die Seitenmuster erweitert (Phase 5).** Die Geräteklassen-Prüfung meldet jetzt
  auch seitlich scrollende Karten am Smartphone, eine Hauptaktion außerhalb des ersten Bildschirms,
  mehr als eine Hauptaktion im Seitenkopf, verschachtelte `.hud-box`en und Text im alten Grau.
  Tabellenzeilen-Links tragen einheitlich die Test-ID `row-link` (REQ-UI-009, REQ-UI-027).

- **Startseite: „Angemeldet" bei den nächsten Einsätzen.** In „Nächste 7 Tage" trägt jeder Einsatz,
  für den man selbst angemeldet ist, den Chip „Angemeldet". Die Missionsliste der API liefert dafür
  pro Zeile das Feld `signedUp` für den Aufrufer (REQ-MISSION-012).

- **Profitberechnung nennt die Terminals der Route.** Jede Zeile zeigt „Kauf <Terminal> · <Preis>"
  und „Verkauf <Terminal> · <Preis>", der Ort des Terminals erscheint als Tooltip. Die API liefert
  dafür vier neue Felder je Zeile (REQ-UI-027).

- **Materialbörse im neuen Muster.** Tabs „Angebote · Gesuche" mit „Alle · Meine" statt vier Tabs,
  eine Schaltfläche „Angebot erstellen" bzw. „Gesuch erstellen" mit Auswahl Material/Item statt vier
  Buttons, Filter als Popover mit Chips und Sortiermenü. Alte Links auf die Börse funktionieren
  weiter (REQ-MARKET-009/-018).

- **Startseite und Formulare im neuen Muster (Phase 2).** Die Startseite zeigt die nächsten 7 Tage als
  Liste mit Datumsblock, daneben Information und die neuesten Benachrichtigungen. Neuer Auftrag,
  Einbuchen, Mitglied bearbeiten (mit Reitern), Systemeinstellungen, Information und
  Benachrichtigungsregeln haben nummerierte Abschnitte und eine fixierte Aktionsleiste (REQ-UI-027).

- **Rechtliches, Organigramm, Verbundene Anwendungen und Schiffsdaten im neuen Muster.** Diese
  Seiten haben Seitenkopf und Karten statt HUD-Box; die Datenschutzerklärung hat ein
  Inhaltsverzeichnis, das Organigramm ist auf dem Smartphone eine eingerückte Liste, und „Alle
  unfitted" sitzt bei den Schiffsdaten im „⋯"-Menü (REQ-UI-027).

- **Profil als eine Einstellungsseite.** Abschnitts-Navigation links, eine Speichern-Leiste, die nur
  bei Änderungen erscheint und alle geänderten Abschnitte speichert.

- **Einsatz- und Operationsdetail im neuen Muster.** Der Einsatz hat drei Reiter (Übersicht ·
  Teilnehmer & Einheiten · Finanzen & Auszahlung); statt des Reiters „Verwaltung" öffnet
  „Bearbeiten" einen Bearbeitungsmodus, „Anmelden" ist die Hauptaktion, Löschen liegt im „⋯"-Menü.
  Die Operation zeigt eine Kennzahlenleiste und vier Reiter (Übersicht · Einsätze · Auszahlung ·
  Finanzen) und wird in einem Dialog bearbeitet (REQ-MISSION-004/011).

- **Hangar: Versicherung als „Keine · Monate · LTI".** Statt einer Liste mit 122 Einträgen; Monate
  als Zahl von 1 bis 120.

- **Hangar: eine Seite mit Tabs „Meine Schiffe" · „Org-Einheit".** Die Org-Einheitsübersicht ist
  jetzt der zweite Tab (Schiffstypen als Baumzeilen mit Einsatzbereitschafts-Balken); „Meine
  Schiffe" filtert mit „Alle · Bereit · Nicht bereit" und zeigt „n von m einsatzbereit". Import,
  Home-Location und „Hangar leeren …" sitzen im Seitenkopf (REQ-HANGAR-001/002).

- **Listenseiten im neuen Muster (Phase 1).** Einsätze, Operationen, Benachrichtigungen, Aufträge,
  Materialbedarf, Lager, Sammelübersichten, Materialien, Mitglieder, Beförderung und alle
  Admin-Listen haben einen Seitenkopf mit Zähler, eine Werkzeugleiste mit Suche, Segment-Schalter und
  Filter-Popover, entfernbare Filter-Chips und Tabellen, deren Zeile der Link ist und die auf dem
  Smartphone stapeln; Status sind übersetzt, leere Listen zeigen einen Leerzustand (REQ-UI-027).

- **Mein Inventar: Blueprints mit Dialog und Craft-Status.** „Blueprints hinzufügen" öffnet einen
  Dialog, „SC Extractor laden" und „Alle löschen …" liegen im ⋯-Menü; die Seite hat eine Suche,
  „Alle · Craftbar" und „Raffinerie einrechnen". Jede Zeile zeigt Status-Punkt und „3×", das Detail
  eine Kennzahl und die Zutaten mit Bedarf, Vorrat und Qualität (REQ-INV-008/048).

- **Blueprint-Verfügbarkeit: Besitzer als Chips, Suche nach Personen.** Die ersten vier Besitzer
  stehen direkt in der Zeile, „+ n weitere" klappt den Rest auf; die Suche findet auch Besitzer
  innerhalb der eigenen Einheiten (REQ-INV-012/013).

- **Einsätze und Operationen: Zeitraum „Kommend · Vergangen · Alle".** Ersetzt die Checkbox
  „Vergangene anzeigen"; die gespeicherte Auswahl wird übernommen.

- **Beförderung und Einsatzdaten im neuen Muster.** „Themenbereiche verwalten" und „Einsatzdaten
  verwalten" sind Listen mit Detailbereich, deren Auswahl als Link erhalten bleibt; die
  Rangvoraussetzungen stehen als Matrix Rangsprung × Themenbereich. „Beförderungssystem" zeigt den
  Rangpfad als Stufen, „Meine Bewertungen" den Fortschritt zum nächsten Rang (REQ-PROMO-002/003).

- **Benachrichtigungen: „Ungelesen · Alle" und Links.** Die Seite zeigt zunächst nur Ungelesenes;
  Benachrichtigungen zu Aufträgen, Materialbörse, verbundenen Anwendungen und Admin-Vorgängen
  führen direkt zur Seite (REQ-NOTIF-022).

- **Kartellbank: Kontodetail mit Kennzahlen und Reitern.** Beide Kontodetailseiten zeigen Saldo,
  Ziel, ± 30 Tage und Buchungen als Kacheln, darunter die Reiter „Buchungen" und „Konto-Info" bzw.
  „Ziel & Sichtbarkeit"; die Historie hat „30 Tage · 90 Tage · Zeitraum …" und die Spalte „Saldo
  nach Buchung", einklappbare Bereiche entfallen. Auf der Org-Einheits-Bank heißt der Reiter jetzt
  „Anträge an unsere Konten", und „Laufende Anträge" zeigt den Freigabeweg.

- **Buchungsanträge: Status als Segment.** „Ausstehend · Bestätigt · Abgelehnt · Alle" ersetzt die
  Status-Checkboxen, „n warten auf dich" zählt die entscheidbaren Anträge; wartet ein Antrag auf
  eine Freigabe, steht „wartet auf …" in der Zeile. Die KRT-Freigaben sind eine Stufen-Leiste.

- **Auftragsverwaltung: „Meine · Zu bearbeiten · Alle".** Wer beides sehen darf, wechselt zwischen
  eigenen und allen Aufträgen; „Zu bearbeiten" zeigt die Aufträge, für die die eigene Einheit als
  bearbeitende Einheit zuständig ist. Dafür nimmt `GET /api/v1/orders` den neuen Parameter
  `toProcess` an (REQ-ORDERS-040).

- **Auftragsdetail im neuen Muster.** Oben zeigt „Geliefert / benötigt" mit Balken den Fortschritt;
  die Reiter richten sich nach der Auftragsart (Material: Bedarf · Übergaben · Bearbeiter ·
  Verknüpft; Item: Items · Materialien · Herstellung · Übergaben · Bearbeiter · Verknüpft), leere
  Reiter entfallen, Übergaben laufen über „Übergabe erfassen" (REQ-ORDERS-026).

- **Neues Erscheinungsbild der Website, Grundlage (Phase 0).** Fließtext in Lato 400 statt 300, nur
  noch die Seitentitel orange, Zwischenüberschriften weiß; dazu neue Bausteine für Seitenkopf mit
  „⋯“-Menü, Werkzeugleiste mit Filter-Chips, Segment-Schalter, Listentabellen, die auf dem Smartphone
  stapeln, und Formulare mit fixierter Aktionsleiste. Breakpoints nur noch 768/1024/1440 px
  (REQ-UI-027, REQ-UI-009, ADR-0242).

- **Mein Lager und Globales Lager im neuen Muster.** Filter im Popover mit Chips, „Alle · Persönlich
  · Gemeinsam" statt zweier Haken; Ausbuchen, Umbuchen und Einheit ändern für markierte Einträge
  stehen in einer Auswahlleiste, die erst bei einer Auswahl erscheint. „Globales Lager leeren" liegt
  im „⋯"-Menü (REQ-INV-034/036/037/046).

- **Eigenes internes OpenAPI-Dokument für die Exchange-Relay-Schnittstelle.** Die 14 Operationen
  unter `/api/v1/exchange/**` stehen jetzt in `exchange-relay.openapi.json` mit eigener
  Aktualitätsprüfung statt in `openapi.json`; der Vergleich mit dem letzten Release prüft beide
  Dokumente. Keine Verhaltensänderung (REQ-XCH-039).

- **Leitung als Liste mit Detailbereich.** Links der Einheitenbaum (OL · Bereiche · Staffeln ·
  Spezialkommandos) mit Suche nach Einheiten und Personen, rechts die gewählte Einheit mit „Mitglied
  hinzufügen" und den Reitern „Mitglieder · Kommandogruppen". Rang und Kommandogruppe speichern
  sofort bei Auswahl, und die Mitglieder eines Spezialkommandos werden direkt auf „Leitung"
  verwaltet (REQ-ROLE-004).

- **Aufträge: Qualität bei Übergabe und Herstellung selbst wählen.** Braucht ein Auftrag ein Material in
  mehreren Qualitätsstufen, wählst du bei der Übergabe je Position die Stufe (vorbelegt, änderbar). Die
  Herstellung schlägt die niedrigste passende Qualität vor (REQ-ORDERS-038/039).

- **Aufträge: Qualitätsstufen als pflegbarer Katalog.** Admins legen Stufen mit Code, Mindestqualität
  und deutscher/englischer Bezeichnung unter „Qualitätsstufen“ an; neue Stufen brauchen kein Release.
  „Keine“ und „Gut (650+)“ bleiben unverändert (REQ-ORDERS-036, ADR-0241, Migration V261–V264).

- **Handel im neuen Muster.** Die Preis-Übersicht zeigt, wie alt die UEX-Preise sind, markiert je
  Material den besten Verkauf (grün) und Einkauf (blau) und die Spanne; die Material-Detailseite hat
  vier Kennzahlen und eine nach Verkaufspreis sortierte Terminal-Tabelle mit Ort; die
  Profitberechnung ist nach Max Profit sortiert und nummeriert.

- **Backend: Modulkarte und eingefrorene Modulkopplung (Guard G-09).** Eine Domain-Map ordnet jede
  Backend-Klasse einem der 26 Zielmodule zu; ein ArchUnit-`modules()`-Test friert die heutigen 138
  Kanten gegen die Rangordnung ein, neue scheitern. Spring Modulith 2.1.1 läuft nur im Testumfang
  (REQ-MOD-001…005).

- **Raffinerie im neuen Muster.** Die Liste teilt sich in „Läuft · Abholbereit · Abgeschlossen ·
  Alle" mit Zählern; Suche nach Besitzer, Ort, Methode oder Material und das Blättern laufen
  serverseitig über alle Seiten. Anlegen und Detail sind ein nummeriertes Formular mit Statuskarte
  und „Ausbeute einlagern" als Hauptaktion (REQ-REFINERY-019).

- **Berechtigungsmatrix des Backends als geprüfte Datei.** `authorization-matrix.txt` hält für jede
  Operation die entscheidende URL-Regel und das wirksame `@PreAuthorize` fest, dazu die
  Service-Gates; `AuthorizationMatrixTest` schlägt bei jeder Abweichung fehl (REQ-SEC-074).

- **Sicherheitsausdrücke werden beim Build geprüft.** Jede Bean-Referenz in `@PreAuthorize` muss im
  Kontext mit Namen und Parameterzahl auflösbar sein, die Sicherheits-Beans tragen feste Namen, und
  kein Gate darf über `this` umgangen werden (REQ-SEC-075, REQ-SEC-076).

- **Metrik und Alarm für nicht auswertbare Sicherheitsausdrücke.** Ein solcher Fehler bleibt ein
  `400 ILLEGAL_ARGUMENT`, wird aber als `basetool_security_expression_failures_total` gezählt und
  löst `SecurityExpressionEvaluationFailed` aus (REQ-OBS-020).

- **Backend-Wächter für Daten und Transaktionen (Modularisierung, Phase 0).** Tests prüfen jetzt, dass
  jede Tabelle genau einem Modul gehört, Trigger und natives SQL fremde Tabellen nur über gelistete
  Ausnahmen erreichen, jede Mitgliedsreferenz in Löschung, Datenauskunft und Kontozusammenführung
  geregelt ist, Audit nie nach dem Commit geschrieben wird und Mutatoren keine gecachte Instanz
  verändern (REQ-DATA-020…022, REQ-AUDIT-007). Keine Verhaltensänderung.

- **Datenaustausch: der eingefrorene Vertrag wird beim Bauen geprüft.** Backend-Antworten werden gegen die
  veröffentlichten Schemas und Fixtures geprüft, jede Gateway-Route hat eine festgeschriebene Antwort, die
  gemeinsamen Bezeichner von Backend, Gateway und Frontend stehen an einer Stelle, und ein PR am Austauschpfad
  braucht das Label `e2e` (REQ-XCH-036…-038). Die Refinery-Entwurfsroute hat einen eigenen Request-Typ mit
  identischem JSON; das Verhalten bleibt unverändert.

- **Ingest-Gateway: nach Zuständigkeit paketiert, mit Strukturregeln.** Die Klassen liegen jetzt in 15
  Paketen nach Aufgabe (`edge`, `auth`, `gate`, `relay`, …) statt nach Art; ein ArchUnit-Test verbietet
  Paketzyklen, ausgehende HTTP-Aufrufe außerhalb von `relay` und Redis außerhalb von `registry`, `store`
  und `handoff` (REQ-INGEST-013/-014). Reine Verschiebung, das Verhalten bleibt unverändert.

- **Keycloak-Provider: Registrierungen und Keycloak-Version werden beim Bauen geprüft.** Ein Test lädt
  alle sechs Service-Registrierungen samt Provider-ID, und `repo-lint` schlägt fehl, wenn die
  Keycloak-Version im Katalog und das Keycloak-Image in Compose, Quadlet und Sandbox verschiedene
  Minor-Versionen nennen (REQ-OPS-040). Die Klassen liegen jetzt in `discord`, `gate` und `exchange`;
  das Verhalten bleibt unverändert.

- **Frontend: Routen, Rechte und Sitzungstypen sind gegen Verschiebungen gesichert.** Eine
  committete Routen-/Rechte-Tabelle, eine Pflicht-`@PreAuthorize` pro Handler, die statische Prüfung
  aller `T(…)`-Verweise und View-Namen in Templates und eine aus dem Code abgeleitete Liste der
  Sitzungstypen lassen den Build scheitern, statt dass ein verschobener Controller oder ein Formular
  still ein Recht oder Flash-Werte verliert (REQ-FE-025…027). Organigramm, Schiffsdaten und
  „Ankündigung gelesen" tragen ihr `isAuthenticated()` jetzt selbst; das Verhalten ist unverändert.

### Changed

- **Nicht rückgängig zu machen: die Migrationen V261–V265.** `V262`–`V264` setzen `quality_tier_id` auf
  `NOT NULL` (Auftragsmaterial, Auftrags-Artikelmaterial, Materialanspruch), `V264` löscht den alten
  Unique-Index von `material_claim`, `V265` begrenzt jede Qualität per `CHECK` auf 0–1000 und bricht den
  Backend-Start bei einem Wert außerhalb ab. Ein reiner Code-Rollback auf v1.13.7 ist danach nicht möglich
  (Schreibzugriffe auf Aufträge schlagen fehl); der Rückweg ist die Wiederherstellung des Backups, das
  unmittelbar vor der Beförderung gezogen wurde (`docs/RELEASE_1.14.0_PRODUCTION_RUNBOOK.md`).

- **UEX und SC Wiki werden nur über externe Adressen angesprochen.** Der Abruf lehnt Namen ab, die auf
  interne, Loopback- oder Link-Local-Adressen auflösen, folgt keiner Weiterleitung und läuft höchstens
  vier (UEX) bzw. zwei (SC Wiki) Aufrufe gleichzeitig. Eine auf einen internen Host zeigende
  `app.uex`- oder `app.scwiki`-URL funktioniert damit nicht mehr (REQ-SEC-081).
- **Frontend-Code nach Fachbereichen gepackt (Betrieb).** Controller, DTOs und Formulare liegen in
  `frontend.<bereich>.web` / `.model`, der Kern in `frontend.kernel.*`; die Logger-Kategorien aller
  Frontend-Klassen ändern sich. Nur nach
  einem Release mit der exakten Session-Liste (F2) ausrollen: eine noch offene Weiterleitung verliert
  beim Deploy einmalig ihre Flash-Werte, die Anmeldung bleibt (REQ-FE-032, `deployment.md`).
- **Auswahlfelder nach abgelaufener Sitzung führen zur Anmeldung.** Ist die Sitzung abgelaufen, zeigt
  eine Mitglieder-, Material- oder Kontosuche nicht mehr stumm „keine Treffer", sondern leitet zur
  Anmeldung weiter; dasselbe gilt für alle anderen nachgeladenen Listen und Downloads. Alle Lesezugriffe
  laufen über `krtFetch.get` / `getJson` (REQ-FE-031).

- **Unterstützte Browser: Chrome 122, Firefox 131, Safari/iOS 18.4 oder neuer** („Baseline 2025",
  ADR-0239). Typprüfung und ESLint prüfen die Skripte jetzt auf ES2025 (REQ-FE-018).

- **Gewinnberechnung: Ort des Terminals in der Route.** Der Ort steht jetzt in Klammern hinter dem
  Terminal („Kauf TDD (Hurston · Lorville) · 20") statt nur im Tooltip, damit er auch auf dem
  Smartphone sichtbar ist (REQ-UI-027).

- **Abhängigkeiten aktualisiert.** Flyway 13.9.0, Bucket4j 8.21.0, commons-lang3 3.21.0, Jackson 2.22.3
  und 3.2.3 sowie json-schema-validator 3.0.8. Lombok und google-java-format bleiben bewusst stehen.

- **Monitoring-Images aktualisiert.** Alloy v1.20.1, Tempo 3.1.0 (neue Blöcke im Format vParquet5) und
  redis_exporter v1.93.0, jeweils per Digest gepinnt. Konfiguration und Dashboards bleiben unverändert;
  Compose und Quadlet-Units sind nachgezogen.

- **Aufräumen nach der Website-Überarbeitung (Phase 4).** `inline-migration.css` ist entfernt, die
  letzten `krtm-*`-Klassen sind Design-System-Bausteine oder Seitenregeln; Bank-Administration hat
  Seitenkopf und Hinweis-Boxen. Tote CSS-Regeln, Skripte und 205 Sprachschlüssel sind weg; das
  Bank-Kontodetail ist auf großen Bildschirmen so breit wie die übrigen Seiten (REQ-UI-027).

- **Kartellbank: „Bestätigen" nur, wo du bestätigen darfst.** Die Antragswarteschlange zeigt die
  Bestätigen-Aktion nur noch bei Anträgen, für die dir die passende Konto-Berechtigung zusteht; sonst
  steht dort „wartet auf berechtigte Bankmitarbeiter". Die Queue-API liefert dafür pro Antrag
  `callerMayConfirm` (REQ-BANK-023).

- **Blueprints: Fehlmenge wieder sichtbar.** Ist der Vorrat einer Zutat zu knapp, steht unter dem
  Vorrat wieder „fehlt n“ (REQ-INV-048).

- **Auftragsdetail: Reiter „Hersteller“.** Der Reiter, der zeigt, wer ein Item craften kann, hieß
  „Herstellung“ wie das Buchen der Herstellung im Reiter „Items“; er heißt jetzt „Hersteller“
  (REQ-ORDERS-026).

- **Build: Configuration-Cache auch für lokale Builds.** `gradle.properties` schaltet ihn ein;
  `--no-configuration-cache` schaltet ihn für einen Lauf ab (BLD-PERF-04).

- **CI: Cache-Janitor behält je Gradle-Job nur den neuesten Cache** und warnt, wenn der Actions-Cache
  nach dem Aufräumen über 8 GiB liegt (CI-01).

- **Tests: PostgreSQL-Testcontainer per Digest.** Die Backend-Tests starten genau das Produktions-Image
  (`TestImages.POSTGRES`, gegen Compose und Quadlet-Unit geprüft; TST-18).

- **CI: Dependabot-Digest-Bumps von Redis und PostgreSQL ziehen `TestImages` mit.** Der Compose-Follow-up
  setzt die Digest-Konstanten auf den Compose-Pin, statt `TestImagesTest` rot zu lassen (REQ-OPS-035,
  ADR-0215).

- **Doku: Verlängerung der OWASP-Suppressions beschrieben** (CONTRIBUTING, SEC-16).

- **Modularisierung: die Entscheidungen sind festgehalten.** ADR-0231 bis ADR-0239 (Modulschnitt,
  Zusammenspiel der Module, Prüfwerkzeuge, harter API-Schnitt mit erzwungenem App-Update, Fehlermodell,
  Zugriffsregeln je Fachbereich, NullAway, `switch` ohne `default`, Browser-Baseline 2025), dazu
  REQ-API-001/009/010 und REQ-FE-018. Checkstyle akzeptiert `_` als Namen eines leeren `catch`.

- **Architekturtests schlagen bei verschobenen Klassen an.** Die ArchUnit-Regeln des Backends wählen
  Klassen nach Rolle (`@RestController`, `@Service`, Repository, `@Mapper`, `@Entity`) und Klassenliteral
  statt nach Paket- und Namensstrings, jede Regel prüft eine Mindestauswahl, und ein Metatest prüft, dass
  jeder verbliebene Klassenname auflösbar ist (REQ-SEC-073). Eine Verschiebung lässt den Build scheitern,
  statt eine Regel still leerlaufen zu lassen.

- **API: mehr Bereiche werden nie zwischengespeichert.** Admin, Audit, Verbundene Anwendungen,
  Datenaustausch, Leitung, Live-Sync, Materialbörse, Benachrichtigungsregeln, Aufträge, Organigramm,
  SK-/Staffel-Mitglieder und der eigene Nutzungsbedingungs-Status antworten jetzt mit
  `private, no-store` statt `no-cache, must-revalidate` (REQ-SEC-031); ein Test schlägt fehl, wenn
  eine neue API-Familie nicht eingeordnet ist.

- **API: höchstens 1 000 Einträge pro Seite.** Nur Preismatrix, Preisübersicht, Materialpreise,
  Terminals und die UEX-Ortskataloge erlauben weiter 100 000 (REQ-API-005); Frontend und App fordern
  sonst nirgends größere Seiten an.

- **Datenaustausch: ein Refinery-Entwurf verlangt laut Schema mindestens einen Auftrag.**
  `refinery-draft.schema.json` setzt `minItems: 1` auf `orders`, wie das Backend es schon immer verlangt; eine
  leere Liste lehnt jetzt das Gateway selbst mit `400 SCHEMA_INVALID` und `errors[]` ab statt des weitergereichten
  Backend-Fehlers. Dasselbe gilt für `goods` und `sourceImages` jedes Auftrags, die ebenfalls mindestens
  einen Eintrag verlangen. Keine Vertragsänderung im Sinne von v2 (REQ-XCH-026).

- **Build: Qualitätsschwellen pro Modul ausdrücklich.** Testheap, JaCoCo-Schwellen und PIT-Ziele
  stehen in `<modul>/build-settings.properties`; fehlt ein Wert, bricht die Konfiguration ab, statt
  still auf 0.50/0.40 zu fallen (REQ-OPS-037). Die Werte sind unverändert.

- **Build: Prüfungen, die an Pfaden hängen, schlagen fehl statt still zu schrumpfen.** Neue Prüfung,
  dass jeder Eingabepfad der Build-Skripte existiert; i18n- und Seiten-CSS-Scans lesen Unterordner;
  ein Frontend-DTO ohne Backend-Gegenstück fällt durch; ein `ContextShapeTest` je Anwendung zählt
  geplante Jobs, Transaktions-Listener, Controller und Filterketten (REQ-OPS-038).

- **Tests: das Test-Profil setzt nur noch der Build.** 237 überflüssige `@ActiveProfiles("test")`
  sind entfernt; sie teilten Springs Test-Context-Cache, ohne etwas zu ändern. Ein Test je Anwendung
  verhindert, dass sie wiederkommen (REQ-OPS-039).

- **Tests: Testklassen teilen sich ihre Spring-Kontexte.** Das Backend startet 34 statt 46
  Anwendungskontexte, das Frontend 19 statt 21: ungenutzte Mocks sind entfernt, acht Klassen nutzen
  den gemeinsamen Mock-Satz `@LeafServiceMockTest`, Sicherheits-Beans bleiben echt. Ein Budget-Test
  je Anwendung verhindert, dass der Cache wieder zerfällt (REQ-OPS-041).

- **CI: Mutationstests auch für den Ingest-Gateway.** Der wöchentliche PIT-Lauf (`pitest.yml`) prüft
  jetzt auch `ingest`, mit eigenem Timeout und demselben Abschluss-Gate; mutiert werden alle
  Zuständigkeitspakete mit Gates und ihrem Zustand statt nur der früheren `service`-Klassen (MB-07).

- **Die Mindestversion der Android-App gehört jetzt zum Release** (REQ-API-020). Untergrenze, neueste
  Version und Release-Seite stehen fest in der `application.yml` des Backends (17 / 17) und gehen bei
  einem Rollback mit zurück. `APP_ANDROID_MINIMUM_VERSION_CODE`, `…_LATEST_VERSION_CODE` und
  `…_RELEASES_URL` werden nicht mehr gelesen; für den Notfall gibt es die leeren
  `APP_ANDROID_*_OVERRIDE`, die beim Start mit `WARN` und nach einem Tag als Alarm
  `AndroidVersionPolicyOverrideActive` auffallen.

- **Stillgelegte App-Endpunkte antworten `410 APP_UPDATE_REQUIRED`** statt mit einem Fehler, auch ohne
  gültiges Token, damit die App ihre Update-Sperre zeigt (REQ-API-020). Die Liste
  `api/retired-operations.txt` ist noch leer; bis dahin ändert sich nichts.

- **API-Vertrag: Die Liste der App-Aufrufe ist jetzt Teil des Vertrags.** Die eingefrorene Menge deckt
  jeden Aufruf der App ab (elf fehlende Operationen und sieben Query-Parameter ergänzt); ein Bruch gegenüber
  dem letzten Release muss in `declared-breaks.txt` stehen, und dieser Vergleich läuft in CI verpflichtend
  statt still übersprungen zu werden (REQ-API-016, REQ-API-017).

- **API-Dokumentation: `no-store`-Bereiche ohne ETag und `304`.** `openapi.json` beschreibt für die
  nie zwischengespeicherten API-Familien nur noch `Cache-Control: private, no-store`, wie das Backend
  antwortet; ETag und `304 Not Modified` stehen nur bei den revalidierbaren (REQ-SEC-031).

- **`openapi.json`: ein Tag pro Fachdomäne, Vertragsstufe pro Operation.** Jede Operation trägt genau
  ein Domänen-Tag (22 Domänen, `x-domain`) und ihre Stufe `x-contract-tier` (T0/T1/T2, Quelle
  `api/contract-tiers.txt`); die Change-Set-`Op`s von Blueprint und Schiff sind erstmals richtig
  dokumentiert, und der Generator prüft das Dokument vor dem Schreiben (REQ-API-018).

- **Fehlercodes: ein Register statt verstreuter Strings.** Alle 50 Problem-Codes des Backends stehen in
  `CoreProblemCode` und in `problem-codes.txt`; `openapi.json` dokumentiert `code` mit seinen Werten,
  `correlationId`, `fieldErrors` und 429 auf allen `/api/**`-Operationen (REQ-API-019).

- **API-Edge: Die öffentliche API lässt genau die eingefrorenen Operationen durch, nach Verb und Pfad.**
  Die Freigabe ist eine aus dem Vertrag generierte nginx-Map statt Pfad- und Präfixregeln; alles andere
  beantwortet die Edge mit 404 (auch die bisherigen 405). `GET /api/v1/me/layout`, `POST /api/v1/job-types`
  und Pfade unter `/api/v1/me/` und `/api/v1/terms/`, die die App nicht aufruft, sind dort nicht mehr
  erreichbar; die App selbst ändert sich nicht (REQ-API-021, REQ-OPS-042). `HEAD` wird auf dem
  öffentlichen API-Host nicht mehr durchgelassen.

- **Mehr API-Antworten sind `private, no-store`.** Jede `/api`-Familie, die nicht ausdrücklich als
  teilbar eingestuft ist, gilt als persönlich; darunter jetzt `/orders` (außer dem Artikelkatalog) und
  `/exchange` (außer dem Katalog). Diese GETs tragen kein ETag und kein `304` mehr (REQ-SEC-031).

### Fixed

- **Benachrichtigungs-Stream: kein ERROR mehr, wenn der Browser geht.** Schloss ein Browser den
  Live-Stream genau während eines Ereignisses, schrieb das Frontend einen `IllegalStateException`
  als ERROR ins Log. Ein abgebrochener Schreibvorgang beendet jetzt nur noch die Verbindung zum
  Backend (Frontend, REQ-NOTIF-010).

- **Lager: `canEdit` sagt die ganze Wahrheit.** Das Feld war für ein einfaches Mitglied auch auf den
  Zeilen anderer Mitglieder seiner Einheit `true`, obwohl jede Zeilenaktion dort mit 403 abgelehnt
  wird; die App bot deshalb Aktionen an, die scheiterten. Jetzt gilt: Besitzer oder Logistiker und
  höher, im eigenen Bereich (API, REQ-SEC-047).

- **Hinweis-Toasts schlucken keine Klicks mehr.** Ein eingeblendeter Erfolgs- oder Fehler-Toast
  (unten rechts) fing fünf Sekunden lang jeden Klick auf das ab, was er verdeckte – etwa den
  Löschen-Knopf einer gerade angelegten Materialkategorie. Toasts sind jetzt für die Maus
  durchlässig (styles.css, REQ-UI-008).

- **Admin-Seiten Missionsdaten und Spezialkommandos: Meldungen ohne Anführungszeichen.** Toasts
  und Dialogtitel zeigten ihren Text in `"…"`, weil das Inline-Skript die Übersetzung in ein
  JavaScript-Stringliteral schrieb; die Werte kommen jetzt sauber aus dem Seiten-Bootstrap
  (Templates, ADR-0069).

- **Auftragsdetail und Einsatzdetail: Fehlermeldungen in der Sprache des Nutzers.** Der Ladefehler der
  Lagereinträge eines Auftrags und fünf Ersatztexte der Einsatzseite waren fest auf Deutsch; sie
  kommen jetzt aus den Sprachdateien, ein Test findet fest verdrahteten Text in Skripten (i18n).

- **Request-Metriken fallen nicht mehr nach 100 Endpunkten weg.** Backend und Frontend durften nur
  100 verschiedene `uri`-Werte in `http.server.requests` / `http.client.requests` führen; jeder
  danach erstmals aufgerufene Endpunkt fehlte in 5xx- und Latenz-Alerts und Dashboards. Die Grenze
  liegt jetzt bei 1000, ein Test hält sie über der Zahl der Routen, und `HttpUriTagCapNear` warnt
  vor dem Erreichen (config, REQ-OBS-006).

- **Herstellung: Mengen mit vierter Nachkommastelle werden nicht mehr abgelehnt.** Der Dialog rundet
  jede Verbrauchsmenge auf die Genauigkeit des Materials, bevor er prüft und sendet; vorher ließ er
  sie durch und das Backend antwortete mit „Materialzuweisung deckt den Bedarf nicht exakt"
  (REQ-ORDERS-025).

- **Umbuchen ohne neues Ziel wird im Dialog abgefangen.** Bleiben Nutzer und Ort wie vorbelegt,
  meldet der Dialog das auf Deutsch bzw. Englisch, statt die Anfrage zu senden und den englischen
  Backend-Text zu zeigen; das Backend liefert den Fehler jetzt ebenfalls lokalisiert (REQ-INV-025).

- **Startseite und Buchungsanträge passen wieder auf Smartphone und Tablet.** Auf der Startseite
  brechen Status, „Angemeldet" und „Meine Einheit" am Smartphone in eine zweite Zeile um, statt die
  Seite zu verbreitern; die Antragsliste der Kartellbank stapelt am Tablet die Entscheidungsknöpfe,
  statt seitlich zu scrollen (CSS, REQ-UI-009).

- **Blueprints: Seite scrollt nicht mehr seitlich.** Die unsichtbare Hinweisblase neben
  „Raffinerie einrechnen" verbreiterte die Seite am Smartphone auf 487 px und am Tablet um 104 px;
  verborgene Hinweisblasen belegen jetzt keinen Platz mehr (CSS, REQ-UI-009).

- **Systemeinstellungen: Auftragsbearbeitung pro Spezialkommando wieder schaltbar.** Der Abschnitt
  zeigte seit dem Wegfall des anonymen Auftragsformulars immer „Keine Spezialkommandos gefunden.";
  jetzt listet er alle aktiven SKs mit ihrem Schalter (Frontend-Controller, REQ-ADMIN-001).

- **Datenauskunft: Qualität der Eintragungen.** Der Export zeigt die Qualitätsstufe einer
  Material-Eintragung wieder an; seit dem Stufen-Katalog blieb sie bei neuen Eintragungen leer.

- **Sandbox: Seed läuft wieder.** Die Beispielaufträge des Exchange-Sandbox-Seeds nennen ihre
  Qualitätsstufe; seit V262/V263 brach der Seed an der fehlenden Stufe ab.

- **Aufträge: Übergaben buchen auf die richtige Zeile.** Eine Übergabe verringerte bisher immer die
  erste Zeile eines Materials und löste alle Zuordnungen, sobald diese erfüllt war — auch wenn eine
  zweite Qualitätsstufe noch offen war. Bestand unter der Mindestqualität wird jetzt abgelehnt; die
  Herstellung prüft die Qualität ebenfalls (REQ-ORDERS-038/039).

- **Deploy: kein Fehlalarm mehr während einer Promotion.** Trifft ein Deploy-Tick das kurze Fenster, in dem
  `promote.yml` die fünf `:stable`-Tags nacheinander verschiebt, wartet `deploy.sh` jetzt ab, statt
  `DeployFailed` auszulösen. Erst ein Satz, der länger als `IRI_MIXED_RELEASE_GRACE` (900 s) gemischt bleibt, gilt
  als Fehler.

- **Aufträge: Bestand wird nicht mehr doppelt gezählt, wenn ein Material in mehreren Qualitäten
  gebraucht wird.** Verknüpfter Bestand wird genau einer Stufe angerechnet (höchste Stufe zuerst);
  Auftragsdetail, Materialbedarf, Lager-Auswahl und Exchange-Feed zeigen den echten offenen Bedarf
  (REQ-ORDERS-037).

- **Qualität ist überall auf 0–1000 begrenzt.** Die Datenbank prüft es, Eingaben darüber werden
  abgelehnt, importierte Blueprint-Werte werden gekappt (REQ-DATA-023, V265).

- **Crew-Board auf dem Smartphone: Ziehen unter die Tab-Leiste.** Beim Ziehen eines Teilnehmers scrollt die
  Seite jetzt schon oberhalb der Tab-Leiste, sodass eine verdeckte Einheit erreichbar wird; Loslassen über
  der Tab-Leiste bricht ab, statt die Zuweisung zu entfernen.

- **Org-Einheiten-Auswahl im Menü auf Tablets wieder 44 px hoch** (Touch-Mindestgröße, REQ-UI-009).

- **E2E: nach einem Formular-Submit wartet die Suite, bis die Zielseite geladen ist.** Die nächste
  Navigation überholte sonst die noch ladende Seite; in WebKit verlor der Browser dabei vereinzelt alle
  Cookies, und `JobOrderProductionE2eTest` landete abgemeldet auf `/?error`. Kein Fehler der App.

- **Build: die Node-Skripte unter `frontend/scripts/` werden gelintet und auf Formatierung geprüft.**
  `:frontend:lintJs` und `:frontend:prettierCheck` lasen `scripts/**/*.mjs` entgegen ADR-0130 nicht; jetzt
  tun sie es, und die fünf Skripte sind ohne Verhaltensänderung nach Prettier formatiert. ADR-0222 nennt
  die zwei lokalen Änderungen an `google_checks.xml`, statt es „verbatim" zu nennen.

- **Datenexport (Art. 15/20 DSGVO) vollständig.** Der Export enthält jetzt auch deine zugewiesenen
  Rollen, eine Ernennung zum Grand Admiral, Einsätze mit dir als Partyleiter, Einsatzeinheiten in
  deiner Verantwortung, Interessensbekundungen zu Gesuchen der Materialbörse, Buchungsberechtigungen
  und persönliche Freigabe-Limits auf Bankkonten sowie Buchungsanträge mit dir als Gegenpartei; andere
  Personen bleiben dabei ausgeblendet. Im PDF tragen außerdem die vier Abschnitte der verbundenen
  Anwendungen jetzt einen lesbaren Namen statt ihres internen Schlüssels.

- **Admin: Bearbeiten und Löschen im persönlichen Inventar eines Mitglieds funktionieren wieder.** Das
  Frontend rief `/api/v1/admin/personal-inventory/{id}` statt `…/items/{id}` auf, das Backend lehnte ab.
  Ein neuer Test prüft jetzt jeden Backend-Aufruf des Frontends gegen die `openapi.json` (REQ-FE-028).

- **Parallel geladene Seitenabschnitte senden die Sprache des Nutzers ans Backend.** Einsätze, Operationen,
  Aufträge, Lager, Hangar, Raffinerie, Org-Bank und Einsatzdaten luden Abschnitte ohne `Accept-Language`; der
  `ParallelPageLoader` übernimmt jetzt den ganzen Anfragekontext aus dem `ContextRegistry` (REQ-FE-030).

- **App: Auftraggeber können ihren Auftrag wieder bearbeiten.** Die öffentliche API-Edge ließ
  `PUT /api/v1/orders/{id}/requested` nicht durch, die Bearbeitung in der App endete seit v0.2.0 mit 404.
  Nach dem Deploy ist genau dieser `PUT` freigegeben (andere Methoden bleiben 404).

- **API-Fehler: richtige Status, Codes und Header statt 500 oder leerem Body.** Fehlende Parameter,
  Header, Cookies oder Multipart-Teile antworten `400 BAD_REQUEST`, ein nicht lieferbarer Medientyp
  `406 NOT_ACCEPTABLE` (neuer Code), ein zu großer Upload `413 REQUEST_BODY_TOO_LARGE` statt `500`; jeder
  429 trägt `code = RATE_LIMIT_EXCEEDED`, `Retry-After` und eine Correlation-Id, auch der des
  Pro-Konto-Limits und `POST /api/v1/live-sync/changed` (bisher ohne Body). Vier Bank-Codes zeigen jetzt
  einen übersetzten Titel statt des Schlüssels.

- **Datenschutzerklärung korrigiert: der Sitzungs-Cookie ist `SameSite=Lax`.** Konfiguriert war
  `Strict`, gesetzt wurde aber immer `Lax`; `Lax` bleibt bewusst, weil Anmeldung über Discord und
  Links aus anderen Seiten den Cookie brauchen. Das Frontend setzt jetzt jedes konfigurierte
  Cookie-Attribut tatsächlich, ein Test hält den gesendeten `Set-Cookie` fest.

### Security

- **Frontend-Lint-Werkzeug: `source-map-js` 1.2.2.** Behebt GHSA-68fv-2mgg-jv7q (Denial of Service über
  indizierte Source-Map-Abschnitte) in der Abhängigkeit von Stylelint/PostCSS; läuft nur im Build,
  nicht in der App.

- **Frontend: Trusted Types im Report-Modus.** Jede Seite sendet zusätzlich den Header
  `Content-Security-Policy-Report-Only: require-trusted-types-for 'script'; trusted-types krt-html
  krt-fragment`; ein ungeschützter DOM-Schreibzugriff wird als `csp_violation` gemeldet, nichts wird
  blockiert. Neue Variable `APP_SECURITY_TRUSTED_TYPES` (`report` als Vorgabe, `enforce` erzwingt);
  das Umschalten der Produktion ist ein eigener, freizugebender Schritt (REQ-SEC-064, ADR-0239).

- **Lager: „gestohlen"-Markierung und Zuordnungen fremder Einträge nur noch für Logistiker.** Wie
  Ausbuchen, Notiz und Geliefert verweigern jetzt auch `POST /inventory/{id}/stolen` und
  `POST`/`PATCH`/`DELETE /inventory/{id}/allocation` einem Mitglied unterhalb von Logistiker den
  Eintrag eines anderen Mitglieds mit `403`; bisher reichte die Einheit (REQ-INV-053, REQ-INV-027).

- **Frontend: die Session liest nur noch die 21 Anwendungstypen, die wirklich dort landen.** Statt
  aller 325 Klassen unter `frontend.model` nennt die Session-Allow-List die aus dem Code abgeleiteten
  Formulare und DTOs einzeln; ein neuer Session-Typ ohne Eintrag bricht den Build. Geht als eigenes
  Release vor dem Paket-Umbau des Frontends live (D-10); niemand wird abgemeldet, Konfiguration
  unverändert (REQ-SEC-067, REQ-FE-027).

- **Monitoring: Grafana 13.2.2 → 13.2.3.** Sicherheitsrelease gegen CVE-2026-13719,
  CVE-2026-13720 und CVE-2026-81841 (je mittlere Schwere: Alert-Regeln fremder Ordner lesbar,
  Provisioning-Metadaten durch Editoren setzbar, pausierter öffentlicher Dashboard-Link blieb
  gültig). Digest in Compose und Quadlet aktualisiert; wirkt nach dem nächsten Deploy.

- **Basis-Images auf den aktuellen Stand der Tags gehoben (nur Digests, keine neuen Versionen).**
  
  Temurin JRE/JDK 25.0.4.1+1 (sicherheitsbedingter Sonderrelease), `nginx-unprivileged:1.31.6-alpine`
  mit neuen Alpine-Schichten und der BuildKit-Builder `buildx-stable-1`. Die Log-Signaturen von
  `JvmNativeThreadExhaustion` und `JvmStartupCacheRejected` wurden auf dem neuen JRE erneut geprüft.

- **Ingest prüft den Hostnamen des Backends standardmäßig.** Der Jar-Default von
  `app.ingest.verify-backend-hostname` ist jetzt `true`; nur das `dev`-Profil schaltet ihn ab.
  Compose und Quadlet setzten bereits `true` (ING-SEC-04).

- **Host: `deploy` darf nur noch die podman-Unterbefehle der Deploy-Skripte als `iri` ausführen**
  statt `podman *`; repo-lint prüft die Liste gegen die Skripte. Wirkt erst nach einem Ansible-Lauf
  auf dem Host (OPS-SEC-08).

- **CI: Werkzeuge per Hash gepinnt.** PyYAML, ansible-core/ansible-lint aus `--require-hashes`-Dateien,
  markdownlint-cli2 aus einem Lockfile, Ansible-Collections exakt versioniert (CI-SEC-12).

- **CI: Release-App-Schlüssel in der Umgebung `release`.** `release-prepare`, `refresh-versions` und
  `release-publish` lesen ihn dort; `release-publish` läuft dafür auf dem Push nach `main` und erkennt
  den Release-Merge selbst. Der Owner legt die Umgebung einmalig an und löscht danach das
  Repository-Secret (CI-SEC-16, ADR-0201).

- **Backend: Prüfregeln für Mandantentrennung und Massenzuweisung.** Org-Einheiten-gebundene Aggregate
  tragen `@TenantScoped`; ein Test verlangt für jeden Controller, der solche Daten schreibt, den
  Scope-Gate, und für Request-Bodies `@Valid`, keine Antwort-DTOs und keine servergeführten Felder
  (REQ-ORG-028, REQ-SEC-077, REQ-API-015). 13 Admin-/SPI-Endpunkte validieren ihren Body jetzt;
  gültige Anfragen ändern sich nicht.

- **Pfadgebundene Schutzregeln prüfen sich selbst.** Tests über die echten Endpunkte stellen sicher,
  dass jeder schreibende Endpunkt in der CSRF-Ausnahme liegt, jede Ratenlimit-Regel einen Endpunkt
  trifft und die Ausnahmen der Freigabe-, Nutzungsbedingungs- und Datenaustausch-Filter exakte
  Pfadlisten sind (REQ-SEC-078…080).

- **Die Backend-Clients des Frontends senden nur noch an das Backend.** Jeder `WebClient` lehnt eine Anfrage an
  einen anderen Host als `app.backend-url` ab, bevor das Bearer-Token angehängt wird; ArchUnit hält die Clients im
  Backend-Kern (REQ-FE-029).

- **Build: Jackson-3.2.1-Fehlalarm aus dem Abhängigkeitsgraphen entfernt.** Die Launcher-Suche des
  PIT-Plugins löste die Testabhängigkeiten ohne Spring-Boot-BOM auf und meldete so Jackson 3.2.1
  (Dependabot #40–#46); sie ist abgeschaltet. Ausgeliefert wird weiter das gepatchte Jackson 3.1.7 bzw. 2.21.7.

## [v1.13.7](https://github.com/krt-profit/basetool/releases/tag/v1.13.7) - 2026-10-03

### Added

- **Schnellzugriff (Strg K / ⌘ K).** Ein Suchfeld in der Kopfzeile findet jede Seite, die man sehen darf,
  dazu „Zuletzt besucht" und Aktionen wie „Neuen Auftrag anlegen" oder „Abmelden"; bedienbar per Tastatur.

- **Tab-Leiste auf dem Smartphone.** Einsätze, Lager, Aufträge, Meldungen und „Menü" sitzen unten fest; das
  Menü öffnet als Sheet, die Suche als Vollbild. Die Fußzeilen-Links stehen dort am Ende des Menüs.

### Changed

- **Neues Navigationsmenü.** Das Menü hat einen Menüfilter, Gruppen mit Icons und unten eine Nutzerzeile mit
  „Persönlich", Sprache und Abmelden. „Administration" ist ein eigener Modus (auf Admin-Seiten automatisch),
  „Rechtliches" steht nur noch in der Fußzeile, die Glocke sitzt in der Kopfzeile.

- **Lager einbuchen: „Mit vorhandenem Bestand zusammenführen" erscheint nur noch, wenn es etwas zum
  Zusammenführen gibt.** Das Formular fragt beim Backend (`GET /api/v1/inventory/merge-candidates`), ob
  dasselbe Material in derselben Qualität am selben Ort mit demselben Besitzer und derselben Einheit schon
  liegt; sonst bleibt die Zeile weg. Der Hilfetext nennt die Merge-Kriterien jetzt richtig.

- **„Zuordnen zu" wählt die aktive Org-Einheit vor.** Ist die Einheit aus der Sidebar unter den Optionen,
  steht sie schon ausgewählt (Lager, Hangar, Einsatz, Operation, Raffinerie); sonst heißt die leere
  Auswahl „Bitte wählen" statt des irreführenden „Heimat-Staffel beibehalten".

- **Einbuchen für ein anderes Mitglied: „Zuordnen zu" zeigt dessen Einheiten.** Wer im Globalen Lager
  einen Nutzer wählt, bekommt dessen Org-Einheiten angeboten statt der eigenen.

- **Einbuchen: mehrere Zuordnungen brauchen jede eine Menge.** Eine Auftrags- oder Einsatzzeile ohne Menge
  wurde bisher stillschweigend verworfen; jetzt markiert das Formular sie und bucht erst, wenn sie ausgefüllt
  ist.

### Fixed

- **E2E: nach einem Formular-Submit wartet die Suite, bis die Zielseite geladen ist.** Die nächste
  Navigation überholte sonst die noch ladende Seite; in WebKit verlor der Browser dabei vereinzelt alle
  Cookies, und `JobOrderProductionE2eTest` landete abgemeldet auf `/?error`. Kein Fehler der App.

- **Deploy: die Edge startet vor den Anwendungen.** Ändert ein Release die Edge-Unit, stoppte das eine
  Neustartfenster sie mit und startete sie zuletzt; Backend und Frontend holen die OIDC-Konfiguration
  aber über den öffentlichen Namen, also über die Edge, und kamen nicht hoch. Gilt auch für `backup.sh`.

- **Host-Rolle: Drop-in-Verzeichnisse werden angelegt.** Die Rolle schrieb den Host-Alias für
  `grafana` und `blackbox-exporter` in Verzeichnisse, die es auf einem Host noch nicht gab, und brach ab.

- **Einsatzdaten: „Inaktive anzeigen" bei den Aufgaben lädt die Seite nicht mehr neu.** `sidebar.js`
  schickte das Filterformular zusätzlich zum In-Place-Tausch ab und lud so die ganze Seite; der
  Filter tauscht jetzt nur noch seinen Abschnitt aus, wie bei Staffeln und Frequenztypen.

- **Keine Warnung vor ungespeicherten Änderungen mehr nach einem Filter.** Wer einen Filter oder eine
  Suche umstellt (z. B. „Nutzungsbedingungen", Hangar, Kontoverlauf, Blueprints) und dann blättert oder
  die Seite verlässt, wird nicht mehr gewarnt. Der Filter der Nutzungsbedingungen hat keinen
  „Anwenden"-Button mehr, er greift sofort.

## [v1.13.6](https://github.com/krt-profit/basetool/releases/tag/v1.13.6) - 2026-10-02

### Added

- **Alarm `BackupRetentionNotApplied`.** `backup.sh` meldet die Zahl der Snapshots im Repository und das
  Maximum der Aufbewahrung (`basetool_backup_snapshots`, `basetool_backup_retention_limit`); liegt die Zahl
  darüber, warnt der Alarm.

### Changed

- **Datenaustausch: Lagerposten umfassen das ganze eigene Lager.** Verbundene Anwendungen sehen und
  setzen jetzt alle Lagerzeilen des Mitglieds, persönliche und geteilte, wie „Mein Lager" sie zeigt;
  Ausbuchungen nehmen zuerst persönliche Zeilen und nie reservierten Bestand. `materialKind` liefert
  zusätzlich die UEX-Merkmale `mineral`, `harvestable`, `raw`, `refined`, `buyable`, `sellable`
  (Migration `V260`, ADR-0230). Die Datenschutzerklärung (Abschnitt 3.10) nennt das jetzt so.

### Fixed

- **Backup: die Aufbewahrung greift wieder.** `restic forget` gruppierte nach dem Pfad, und jeder Lauf sichert
  aus einem eigenen Staging-Verzeichnis, also wurde nie ein Snapshot entfernt (109 statt höchstens 17). Jetzt
  gruppiert es nach Host und Tag.

- **Backup: kein `restic init` mehr auf einen Fehler hin.** Initialisiert wird nur ein Repository, das nicht
  existiert; ein 403 des Speichers, ein falsches Passwort oder ein Lock brechen mit restics eigener Meldung im
  Log ab. Veraltete Locks räumt der Lauf vor dem Upload ab.

- **Ansible-Rolle installiert `lib/restic-repo.sh`.** Ohne die Datei bricht das neue `backup.sh` auf dem Host
  beim Start ab; ein Selbsttest prüft jetzt, dass jede eingebundene Bibliothek mitinstalliert wird.

- **Datenaustausch: Rohstoffe behalten ihre Qualität.** Die Regel „Handelsware auf Qualität 0" traf
  jedes Material aus dem UEX-Katalog, auch alle Erze und Metalle; jetzt wird jedes Material mit der
  gesendeten Qualität gebucht. Bereits mit Qualität 0 gebuchte Posten bleiben, bis das Mitglied oder
  die Anwendung sie korrigiert.

## [v1.13.5](https://github.com/krt-profit/basetool/releases/tag/v1.13.5) - 2026-10-01

### Added

- **Betriebsmodus der Session-Typprüfung als Metrik.** Das Frontend meldet den wirksamen Modus
  (`off`/`report`/`enforce`) als `basetool_session_type_allow_list_mode`; so ist nach einem Rollout
  sichtbar, dass `enforce` im Prozess angekommen ist.

### Changed

- **Deploy: nur ein Release auf einmal.** Die Promotion prüft alle fünf Artefakte und ihren gemeinsamen Quell-Commit, bevor sie `:stable` verschiebt; `deploy.sh` verweigert einen Satz aus verschiedenen Commits und versucht es im nächsten Tick erneut. Notausgang: `IRI_REQUIRE_ONE_RELEASE=false`.

### Security

- **Keycloak 26.8.1 schließt Sicherheitslücken.** Darunter CVE-2026-82968 (dauerhafte Verknüpfung mit dem falschen Konto über einen Identity Provider), CVE-2026-15943 und CVE-2026-18569 im OIDC-Broker sowie mehrere Rechte-Eskalationen in der Admin-Verwaltung. Nur der Image-Digest von `quay.io/keycloak/keycloak:26.8` und die SPI-Artefakte ziehen mit; keine Datenbankmigration. Der Tag bleibt `26.8`, daher übernimmt der Deploy den neuen Digest mit dem nächsten Release ohne Betreiberfreigabe und startet Keycloak dabei einmal neu.

- **Keycloak 26.8.0.** Neues Image `quay.io/keycloak/keycloak:26.8`; Provider-JAR, Theme und Realm laufen
  unverändert. Brute-Force-Sperren bleiben jetzt über einen Neustart erhalten (Login-Fehler liegen in der
  Datenbank). Die Mindestversionen für Netty, OpenTelemetry und Jackson im SPI-Build entfallen,
  Keycloak bringt selbst neuere mit (Protobuf bleibt angehoben). Der Tag-Wechsel ist betreibergesteuert: vorher frisches Backup, ein
  Zurückrollen heißt Datenbank wiederherstellen; laufende Anmeldungen müssen einmal neu beginnen.

- **Keycloak-Log ohne Daueralarm.** Die „Full scope allowed"-Warnung (je Token-Anfrage) und der veraltete
  Sticky-Session-Schalter sind abgestellt.

- **Keycloak: Fehler-Events stehen im Log auf INFO statt WARN.** Ein Discord-Callback ohne Login-Cookie (`cookie_not_found`) ist ein Client-Zustand und verstopfte die WARN-Ansicht; die Zeilen und die Event-Metriken bleiben erhalten (`KC_SPI_EVENTS_LISTENER__JBOSS_LOGGING__ERROR_LEVEL`).

- **Keycloak-Infoseite: Buttons einheitlich.** „Zum Basetool" und „Tab schließen" haben jetzt gleiche Breite, Höhe und Rahmen, mit Abstand zum Text darüber.

### Fixed

- **Backend-Fehler auf Seiten und Downloads tragen den richtigen HTTP-Status.** Die Fehlerseite für eine
  Backend-Ablehnung kam bei Navigation oder einfachem `fetch` mit Status 200 statt 404/403/409/…; ein Download, der
  `response.ok` prüft (Übergabeprotokoll), hätte die Fehlerseite als Dokument gespeichert. AJAX-Antworten
  (JSON) waren schon korrekt.

- **Android: Operation anlegen funktioniert.** Die API-Domain lässt jetzt genau `POST /api/v1/operations` durch
  (zuvor 404); `GET`, `PUT`, `DELETE` und ähnliche Pfade bleiben gesperrt. Der Aufruf ist Teil des eingefrorenen
  App-Vertrags.

- **Downloads, Importe und „Alles löschen" bei abgelaufener Anmeldung.** Elf Proxy-Controller (PDF-/Datenexporte,
  P4K-, Hangar- und Blueprint-Import, Hangar-/Lager-„Alles löschen") umgingen die gemeinsame Fehlerbehandlung:
  eine abgelaufene Sitzung führte zu einem Fehler 500 statt zur erneuten Anmeldung, und die Fehler wurden nicht
  gezählt. Sie laufen jetzt über `BackendApiClient`; ein nicht erreichbares Backend meldet 504 statt 500.

- **Raffinerieauftrag: Einlagern nur einmal.** Ein bereits eingelagerter Auftrag lässt sich weder per Bearbeiten wieder öffnen noch ein zweites Mal einlagern (keine doppelten Lagerzeilen und Audit-Einträge). Beim Einlagern wird außerdem geprüft, dass der gewählte Auftrag das Material benötigt (Migration V259, REQ-REFINERY-022). Neue Aufträge entstehen immer als „Offen“; ein mitgeschickter Status wird ignoriert, das Erstellformular bietet keine Statuswahl mehr.

- **Materialbedarf: Suchkopf der Materialauswahl ist wieder deckend schwarz.** Zwei Farbwerte der Oberfläche
  (Materialbedarf-Suche, Kontogruppen-Titel der Bank) verwiesen auf nicht existierende Design-Tokens; ein Test
  prüft künftig jedes `var(--…)`.

- **Mitgliederliste: Dialogtexte werden als JavaScript-Text ausgegeben.** Löschen-, Sync- und
  Zusammenführen-Dialog bekamen ihre Übersetzungen HTML-maskiert; ein Anführungszeichen in einer
  Übersetzung hätte `&quot;` angezeigt.

- **Mein Inventar: Sortierung mit Richtung erreicht das Backend unverfälscht.** Die Sortierangabe wurde doppelt
  kodiert und nie ausgewertet; sie läuft jetzt über `RelayParams` und eine URI-Variable.

### Security

- **Session-Typ-Allowlist: `enforce` ist jetzt überall die Vorgabe.** Code, `application.yml`, Compose und
  Quadlet-Vorlage standen noch auf `report`, Produktion setzte `enforce` per `.env`. `report` ist nur noch
  ausdrücklich wählbar; ein fehlender oder falsch geschriebener Wert fällt auf `enforce` zurück.

- **Mutation-Testing-Lauf prüft jetzt auf Vollständigkeit.** Ein beim Job-Timeout abgebrochener Backend-Lauf
  galt mit seinem Teilbericht als grün; jetzt scheitert der Lauf bei abgebrochenem PIT-Schritt oder fehlendem
  `</mutations>`. Timeout 60 → 120 Minuten (Backend kam zweimal in Folge nicht in 60 durch).

- **Neuer Alarm `ContainerStartTimeMissing`.** Der Crash-Loop-Alarm liest die Startzeiten des Podman-Exporters
  und wurde still blind, wenn dieser keine Container-Serien mehr lieferte; der neue Alarm meldet das. Der Text
  von `ContainerMetricsMissing` nennt den Crash-Loop-Alarm nicht mehr.

- **Keine Namens-Hashes mehr im Log.** Frontend-Logzeilen zur Rollenprüfung und zum Rollenabgleich tragen kein aus dem Benutzernamen abgeleitetes Kürzel mehr.

- **Zugangsdaten verschwinden aus `toString()` und Logs.** Das Scrape-Passwort (Frontend, Ingest) und das Discord-Token im Keycloak-SPI werden nicht mehr ausgegeben; der Log-Maskierer erfasst zusätzlich `password=` und `secret=`.

- **CSV-Export der Beförderungsmatrix neutralisiert Formeln.** Zellen, die mit `=`, `+`, `-`, `@`, Tab oder Zeilenumbruch beginnen, erhalten ein führendes `'`.

- **Browser-IDs werden vor dem Backend-Aufruf geprüft.** Ankündigungs-ID, Mitglieds-ID des Beförderungsfragments, Standard-Blueprint-ID und der Rollen-Code der Bankkonten-Sichtbarkeit und -Limits müssen die erwartete Form haben, sonst antwortet das Frontend mit 400, ohne das Backend zu rufen.

- **Keycloak-Verbindung von Backend und Ingest mit Zeitlimits.** Der an das Zertifikat gepinnte Client
  (Admin-API und JWKS-Abruf) wartete unbegrenzt auf Keycloak; er nutzt jetzt 5 s Verbindungs- und
  30 s (Ingest 10 s) Lese-Timeout.

- **Lager- und Hangar-Rollenprüfung zusätzlich an den Endpunkten.** 13 Lager- und 2 Hangar-Endpunkte
  waren nur über die URL-Regel geschützt; dieselbe Rollenprüfung steht jetzt auch an der Methode, die
  URL-Regel bleibt. Wer Zugriff hat, ändert sich nicht.

- **Suchfelder finden `%` und `_` wörtlich.** In Standorten, Materialien, Nutzern, Missionen,
  Operationen, Schiffen (Hangar und Staffel-Übersicht), Materialbörse und Lager-Auswahl fand ein
  maskiertes Suchzeichen nichts mehr; die Abfragen setzen jetzt `ESCAPE`. Die Staffel-Hangar-Übersicht
  maskierte die Eingabe bisher gar nicht.

- **Katalogsuchen behandeln `%` und `_` wörtlich.** Die Produktsuche der Blaupausen sowie die
  Artikelauswahl für Aufträge und Lager übergaben Eingaben ungeschützt an `LIKE`; die Blaupausen-Abfragen
  setzen zusätzlich `ESCAPE`, ohne das Hibernate das Escape-Zeichen abschaltet.

- **Log-Level zur Laufzeit wieder per Bearer-Token änderbar.** `POST /actuator/loggers/**` scheiterte
  in Produktion am CSRF-Schutz mit 403; der Pfad ist jetzt wie `/api/v1/**` ausgenommen.

- **Live-Sync-Abo schlägt bei unklarem Ergebnis fehl, statt zu öffnen.** Bei 401, 5xx, Timeout, fehlendem Token
  oder voller Prüfwarteschlange wird ein Abo nun abgelehnt; der Tab abonniert bis zu fünfmal mit wachsender
  Wartezeit neu. Sockets mit abgelaufenem oder abgelehntem Token werden geschlossen und verbinden sich
  mit frischem Token neu.

- **Backup und Restore-Drill brechen ohne Digest-Pin ab.** Der Helfer-Container, der Secrets, `.env` und
  Zertifikate liest, fällt nicht mehr auf ein ungepinntes PostgreSQL-Image zurück; ohne lesbaren
  `@sha256:`-Pin endet der Lauf mit `FATAL`, `BackupStaleOrMissing` greift weiter.

- **Keycloak 26.8.0 schließt Sicherheitslücken.** CVE-2026-12388 (Rollen-Eskalation über
  Identity-Provider-Mapper), CVE-2026-14781, CVE-2026-19608 und CVE-2026-93999 (deaktivierte Clients im
  Token), dazu den Geräte-Login für brute-force-gesperrte Konten sowie Jackson und Netty im
  Keycloak-Image.

- **Jackson auf 2.21.7 und 3.1.7 angehoben** (Gradle-Plugins 2.22.3). Schließt CVE-2026-91776 und
  CVE-2026-91777 (beide HIGH) in `jackson-databind` für Backend, Frontend, Ingest, Keycloak-SPI und
  `logging-support`.

- **Jackson auch in Keycloak-SPI, `logging-support` und den Gradle-Plugins angehoben.** Dort lagen
  noch `jackson-databind` 2.21.5, 3.1.5 und 2.22.1 (CVE-2026-68497, CVE-2026-19032,
  CVE-2026-83557), jetzt 2.21.6, 3.1.6 und 2.22.2. Die Images von Backend, Frontend und Ingest
  waren seit v1.13.4 nicht betroffen.

## [v1.13.4](https://github.com/krt-profit/basetool/releases/tag/v1.13.4) - 2026-09-29

### Security

- **Jackson auf 2.21.6 und 3.1.6 angehoben.** Schließt CVE-2026-68497 (HIGH) in `jackson-databind`
  für Backend, Frontend und Ingest.

## [v1.13.3](https://github.com/krt-profit/basetool/releases/tag/v1.13.3) - 2026-09-29

### Changed

- **Build-Warnungen bereinigt.** Keycloak-SPI, Größenlimit-Filter und mehrere Tests nutzen keine veralteten oder ungeprüften Aufrufe mehr.

- **Star-Citizen-Links: Das Fandom-Wiki entfällt.** Es ist stark veraltet (REQ-UI-025).

## [v1.13.2](https://github.com/krt-profit/basetool/releases/tag/v1.13.2) - 2026-09-29

### Changed

- **Star-Citizen-Links: 20 neue Seiten und die Sektion „Offizielles".** Zwölf Seiten von Roberts Space
  Industries (u. a. Roadmap, Status, Ship Matrix, Starmap, Galactapedia) bilden die neue Sektion;
  dazu kommen SC Trading, der Holoviewer, SystemSeven, drei Wikis, SCDL und SC-Links.org
  (REQ-UI-025).

- **Star-Citizen-Links: VerseKit zeigt auf die neue Adresse.** Die Karte führt jetzt zu
  versekit.xharig.com (REQ-UI-025).

- **Keycloak-Theme: Die Seite nach einer Geräte-Anmeldung führt weiter.** Statt nur „Sie können
  dieses Browser-Fenster schließen" bietet sie „Zum Basetool" und „Tab schließen"; lässt der Browser
  das Schließen nicht zu, erklärt sie, wie es von Hand geht (REQ-XCH-005).

## [v1.13.1](https://github.com/krt-profit/basetool/releases/tag/v1.13.1) - 2026-09-28

### Changed

- **Keycloak: Offline-Sitzungen nur noch für die Austausch-Clients.** Der Realm-Provisioner entzieht
  `basetool-frontend`, `backend-service`, `basetool-ingest-gateway` und `grafana` den optionalen
  Scope `offline_access` und nimmt ihn aus den Standard-Client-Scopes des Realms; nur der
  SC Extractor und zugelassene Drittanwendungen behalten ihn (ADR-0202 Amendment 5, REQ-OPS-033).
  Für Mitglieder ändert sich nichts.

- **Datenaustausch: VerseKit ist zugelassen.** `docs/legal/approved-clients.md` führt VerseKit ab
  Version 3.60.0 mit acht Berechtigungen (#2272, #2273); Mitglieder können es unter
  „Verbundene Anwendungen" verbinden.

- **Backend: Handeln für ein Mitglied nur noch über die Austausch-Routen.** Das Ingest-Gateway darf
  `X-Ingest-On-Behalf-Of` nur noch auf `/api/v1/exchange/**` setzen; die früheren Import-Endpunkte
  lehnen den Header ab (REQ-SEC-029).

### Removed

- **Ingest-Gateway: die alten SC-Extractor-Endpunkte sind entfernt.** `/v1/refinery-extract` und
  `/v1/blueprint-preview` gibt es nicht mehr, auch ohne `410`-Hinweis; der SC Extractor sendet seit
  2.10.0 über den Datenaustausch. Mit ihnen entfallen `IRI_INGEST_LEGACY_ENDPOINTS_ENABLED`,
  `IRI_INGEST_ALLOWED_CLIENT_IDS`, `IRI_INGEST_CLIENT_AUDIT_ONLY`, `IRI_INGEST_REQUIRED_SCOPE` und
  `IRI_INGEST_ALLOWED_TOOLS` samt Alarm `IngestUnknownClient` (#2092).

- **Ingest-Gateway: kein generiertes OpenAPI-Dokument mehr.** springdoc, `/v3/api-docs` und
  `ingest/src/main/resources/api/openapi.json` sind entfernt; der Vertrag des Gateways ist allein
  `exchange-v1.openapi.json`, weiterhin unter `/exchange/v1/openapi.json`.

### Fixed

- **Organigramm: Entfernen eines OL-Mitglieds löscht die Grand-Admiral-Zuordnung zuverlässig.** War die
  Organisationsleitung bereits als Hibernate-Proxy geladen, blieb die Zuordnung stehen; das Setzen und
  Entfernen des Grand Admirals scheiterte in diesem Fall ebenfalls.
- **Datenaustausch: das Gateway holt nach einer Abweisung seines eigenen Tokens ein neues.** Lehnt
  das Backend das Dienstkonto-Token des Ingest-Gateways ab (`401`/`403` ohne Austausch-Code),
  verwirft das Gateway es, sodass die nächste Anfrage ein frisches holt, statt bis zum Ablauf
  weiter zu scheitern.

- **Aufträge: „Items bearbeiten" speichert wieder ohne Umweg.** Die bearbeitende Einheit war im
  Bearbeiten-Formular nicht vorausgewählt; weil das Feld Pflicht ist, verwarf der Browser das Speichern
  ohne sichtbare Meldung, und z. B. ein entferntes Item blieb im Auftrag. Beide Einheiten sind jetzt
  mit den gespeicherten Werten vorbelegt (REQ-ORDERS-032).

- **Keycloak: SC Extractor 2.10.0 kann sich wieder anmelden.** Die Geräteanmeldung scheiterte in
  Produktion mit `400 not_allowed`, weil die Standardrolle `default-roles-iri` kein
  `offline_access` enthielt; der Realm-Provisioner ergänzt die Rolle dort und am Client-Scope
  `offline_access` und nimmt sie nie wieder weg (ADR-0202 Amendment 5, REQ-OPS-033).

## Archiv

Ältere Versionen (vor v1.13.1, d. h. v1.13.0 und älter) sind in [CHANGELOG-ARCHIVE.md](CHANGELOG-ARCHIVE.md) archiviert.
