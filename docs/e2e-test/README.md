# E2E-Test Use Cases

Die Use Cases beschreiben Akteure, Vorbedingungen, Schritte und Ergebnisse. Die Übersicht ordnet jede Testklasse einem Use Case, der Rollenreferenz oder einem Diagnosewerkzeug zu.

Die Suite liegt im Source-Set `e2e` des Moduls `frontend` (`frontend/src/e2e/java/…/frontend/e2e/`). Für Aufbau, Cross-Browser-Matrix und Befehle siehe auch den Abschnitt *End-to-end (E2E) tests* im [Projekt-README](../../README.md).

## Übersicht

> **Hinweis zur Abdeckung:** Einsätze/Operationen und Refinery Orders sind **strict-staffel**. Die staffel-übergreifende Zusammenarbeit läuft über organisationsweite Einsätze (UC-10) und den Job-Order-Workspace inkl. Handover (UC-08/UC-09). Details in [Rollen & Scope](rollen-und-scope.md).

<!-- BEGIN generated E2E index -->

### Grund-Flows

| Dokument | JUnit-Tags | Testklassen |
| --- | --- | --- |
| [UC-01 — Login via Keycloak](UC-01-login.md) | `browser-sensitive`, `e2e` | `LoginSmokeE2eTest`, `NavigateCookieJarRestoreE2eTest`, `StoredSessionE2eTest` |
| [UC-02 — Einsatz anlegen](UC-02-mission-anlegen.md) | `e2e` | `MissionCreateE2eTest` |
| [UC-03 — Job Order anlegen](UC-03-job-order-anlegen.md) | `e2e` | `JobOrderCreateE2eTest` |
| [UC-04 — Refinery Order anlegen](UC-04-refinery-order-anlegen.md) | `e2e` | `RefineryOrderCreateE2eTest` |
| [UC-05 — Schiff zum Hangar hinzufügen](UC-05-hangar-schiff-hinzufuegen.md) | `e2e` | `HangarAddShipE2eTest` |
| [UC-06 — Job-Order-Handover protokollieren](UC-06-job-order-handover.md) | `e2e` | `JobOrderHandoverE2eTest` |
| [UC-07 — Kernseiten-Smoke (nicht-destruktiv)](UC-07-kernseiten-smoke.md) | `browser-sensitive`, `e2e`, `smoke` | `CorePagesSmokeE2eTest`, `ScriptLoadOrderE2eTest` |
| [UC-13 — Inventar-Operationen (Ein-/Aus-/Umbuchen, Verkauf, Zuweisung)](UC-13-inventar-operationen.md) | `browser-sensitive`, `e2e` | `InventoryOperationsE2eTest` |
| [UC-15 — Job Order bearbeiten](UC-15-job-order-bearbeiten.md) | `e2e` | `JobOrderEditE2eTest` |
| [UC-16 — Job-Order-Status ändern](UC-16-job-order-status.md) | `e2e` | `JobOrderStatusE2eTest` |
| [UC-17 — Item-Auftrag anlegen & Item-Handover](UC-17-item-order-handover.md) | `e2e` | `JobOrderItemHandoverE2eTest` |
| [UC-19 — Refinery Order einlagern (in das Lager überführen)](UC-19-refinery-order-einlagern.md) | `e2e` | `RefineryOrderStoreE2eTest` |
| [UC-20 — Refinery Order: Lifecycle & Edge Cases (Bearbeiten, Abbrechen, Filter, Validierung)](UC-20-refinery-order-lifecycle.md) | `browser-sensitive`, `e2e` | `RefineryOrderLifecycleE2eTest`, `RefineryOrderLiveSyncE2eTest`, `RefineryOrderGoodsRowE2eTest` |
| [UC-22 — Einsatz: Finanzeintrag anlegen & Detailseite erneut öffnen](UC-22-mission-finanzeintrag.md) | `e2e` | `MissionFinanceEntryE2eTest` |
| [UC-23 — Job-Order-Bearbeiter & Notizen](UC-23-job-order-bearbeiter-notizen.md) | `e2e` | `JobOrderAssigneeNotesE2eTest` |
| [UC-24 — Refinery Order aus Screenshot-Extract importieren](UC-24-refinery-import-extract.md) | `e2e` | `RefineryImportE2eTest` |
| [UC-26 — Mein Inventar: Eintrag anlegen, löschen & veraltet speichern](UC-26-mein-inventar-crud.md) | `browser-sensitive`, `e2e` | `PersonalInventoryCrudE2eTest` |
| [UC-27 — Benachrichtigung: erhalten & als gelesen markieren](UC-27-benachrichtigung-gelesen.md) | `e2e` | `NotificationCenterE2eTest` |
| [UC-28 — Mitglied bearbeiten (In-Place-Save)](UC-28-mitglied-bearbeiten.md) | `e2e` | `MemberEditInPlaceE2eTest`, `MemberHangarE2eTest` |
| [UC-29 — Admin Missions-Stammdaten: Staffel anlegen & löschen](UC-29-admin-missions-stammdaten-staffel-crud.md) | `browser-sensitive`, `e2e` | `AdminMissionDataCrudE2eTest`, `AdminFrequencyTypeReorderWithoutDragE2eTest` |
| [UC-30 — Item-Lager-Operationen (Einbuchen, Um-/Ausbuchen, Zuordnungs-Gate, Live-Sync)](UC-30-item-lager-operationen.md) | `e2e` | `ItemInventoryOperationsE2eTest` |

### Rollen, Mandanten & staffel-/SK-übergreifend

| Dokument | JUnit-Tags | Testklassen |
| --- | --- | --- |
| [Rollen & Mandanten-Scope (Referenz)](rollen-und-scope.md) | `e2e` | `RolePermissionsE2eTest` |
| [UC-08 — Job Order staffel-übergreifend (Staffel A bestellt, Staffel B liefert)](UC-08-job-order-staffel-uebergreifend.md) | `e2e` | `CrossStaffelJobOrderE2eTest` |
| [UC-09 — Handover staffel-übergreifend (Material von B, Empfänger ggf. dritte Staffel)](UC-09-handover-staffel-uebergreifend.md) | `e2e` | `CrossStaffelHandoverE2eTest` |
| [UC-10 — Öffentlicher Einsatz staffel-übergreifend (Teilnehmer aus anderer Staffel)](UC-10-mission-staffel-uebergreifend.md) | `e2e` | `OrgWideMissionCrossStaffelE2eTest` |
| [UC-11 — Spezialkommando (SK) als OrgUnit](UC-11-sk-spezialkommando.md) | `e2e` | `SpecialCommandE2eTest` |
| [UC-12 — Mitgliederbereich: ohne Anmeldung kommt niemand hinein](UC-12-mitgliederbereich.md) | `e2e` | `AnonymousSurfaceE2eTest`, `NoRoleGateE2eTest` |
| [UC-14 — Inventar: Mandanten-Scope (wer sieht/erstellt/bearbeitet was)](UC-14-inventar-mandanten-scope.md) | `e2e` | `InventoryTenancyE2eTest`, `ActiveOrgUnitContextE2eTest` |
| [UC-18 — Job-Order Mandanten-Sichtbarkeit (wer sieht was)](UC-18-job-order-mandanten-sichtbarkeit.md) | `e2e` | `JobOrderTenancyE2eTest` |
| [UC-21 — Refinery Order: Mandanten-Scope (wer sieht/erstellt/bearbeitet/lagert ein)](UC-21-refinery-order-mandanten-scope.md) | `e2e` | `RefineryOrderTenancyE2eTest` |
| [UC-40 — Bereichs-Hierarchie & Ernennungen](UC-40-bereichs-hierarchie-ernennungen.md) | `e2e` | `OrgHierarchyVisibilityMatrixE2eTest`, `RoleAppointmentMatrixE2eTest`, `OfficerReachCrossUnitE2eTest` |

### Weitere Bereiche

| Dokument | JUnit-Tags | Testklassen |
| --- | --- | --- |
| [UC-31 — Kartellbank: Buchen, Dashboard & Admin-Reset](UC-31-kartellbank-buchen-dashboard.md) | `browser-sensitive`, `e2e` | `BankBookingE2eTest`, `BankDashboardE2eTest`, `BankAdminResetE2eTest` |
| [UC-32 — Kartellbank: Einheiten-Anträge, Berechtigungen & Sichtbarkeit](UC-32-kartellbank-antraege-berechtigungen.md) | `e2e` | `BankOrgUnitRequestsE2eTest`, `BankPermissionsE2eTest`, `BankRequestsLiveSyncE2eTest`, `OrgUnitBankVisibilityMatrixE2eTest` |
| [UC-33 — Einsatz: In-Place-Bearbeitung, Crew-Board & Live-Sync](UC-33-einsatz-bearbeiten-live-sync.md) | `browser-sensitive`, `e2e` | `MissionCoreEditInPlaceE2eTest`, `MissionUnitResponsibleClearE2eTest`, `MissionParticipantCountE2eTest`, `MissionListFilterInPlaceE2eTest`, `MissionLiveSyncE2eTest`, `MissionOrganisationLiveSyncE2eTest`, `MissionCrewBoardTouchDragE2eTest`, `MissionOwnerChangeE2eTest`, `MissionPhoneHeadE2eTest`, `MissionPinnedAreasScrollE2eTest`, `MissionTemplateEditorE2eTest` |
| [UC-34 — Operationen: In-Place-Schreibvorgänge & Live-Sync](UC-34-operationen-in-place-live-sync.md) | `browser-sensitive`, `e2e` | `OperationWritesInPlaceE2eTest`, `OperationLiveSyncE2eTest`, `LiveSyncFirstJoinE2eTest`, `OperationMissionCrossPublishLiveSyncE2eTest` |
| [UC-35 — Job Order: Materialbedarf, Herstellung & Lager-Verknüpfung lösen](UC-35-job-order-materialbedarf-produktion.md) | `e2e` | `JobOrderMaterialDemandE2eTest`, `JobOrderProductionE2eTest`, `JobOrderInventoryUnlinkInPlaceE2eTest` |
| [UC-36 — Auftragswarteschlange & Auftragsformular: Live-Sync, Filter, Reaktivierung, Zeilen-Rendering](UC-36-auftragswarteschlange-auftragsformular.md) | `browser-sensitive`, `e2e` | `JobOrderQueueLiveSyncE2eTest`, `JobOrderReactivatePriorityInPlaceE2eTest`, `OrdersSquadronFilterE2eTest`, `OrdersCreateItemLineRendersE2eTest`, `OrdersCreateScuHintRevealE2eTest`, `OrdersCreateMaterialRowsE2eTest`, `OrdersQueueReorderWithoutDragE2eTest` |
| [UC-37 — Materialbörse & Materialsammlung eines Auftrags](UC-37-materialboerse-materialsammlung.md) | `e2e` | `MaterialboardItemStockOfferE2eTest`, `MaterialboardOfferedAmountFieldE2eTest`, `MaterialboardPickerServerSearchE2eTest`, `MaterialboardQuantityFieldExclusivityE2eTest`, `MaterialboardReleaseModalOpensE2eTest`, `MaterialboardRequestModalE2eTest`, `MaterialCollectionDeliveredInPlaceE2eTest`, `MaterialCollectionTransferInPlaceE2eTest`, `MaterialboardItemWithoutBlueprintE2eTest` |
| [UC-38 — Materialien: Preisübersicht & Preiskalkulation](UC-38-materialien-seiten.md) | `browser-sensitive`, `e2e` | `MaterialsOverviewMatrixRendersE2eTest`, `MaterialsOverviewFilterPersistenceE2eTest`, `MaterialsProfitCalculationRendersE2eTest`, `MaterialDetailPriceSortE2eTest` |
| [UC-39 — Lager & Hangar: Ansichten, Filter, Paginierung & Live-Sync](UC-39-lager-hangar-ansichten-filter.md) | `browser-sensitive`, `e2e` | `InventoryStackViewE2eTest`, `InventoryFilterPanelCollapseE2eTest`, `LagerLocationFilterE2eTest`, `InventorySharedLagerLiveSyncE2eTest`, `FilterPersistenceE2eTest`, `HangarPaginationE2eTest`, `LagerTreeDisclosureE2eTest`, `InventoryMultiSelectLabelE2eTest`, `LagerItemAttributeFilterE2eTest`, `LagerTreeLastRowE2eTest`, `LagerViewSwitchFixtureE2eTest`, `HangarBulkUnitE2eTest`, `LagerTreeNameChipE2eTest` |
| [UC-41 — Profil & Standard-Blaupausen](UC-41-profil-blaupausen.md) | `browser-sensitive`, `e2e` | `ProfileDescriptionInPlaceE2eTest`, `ProfilePayoutPreferenceInPlaceE2eTest`, `ProfileBlueprintSharingInPlaceE2eTest`, `ProfileNameWithholdingInPlaceE2eTest`, `DefaultBlueprintsE2eTest`, `ProfileRsiHandleInPlaceE2eTest`, `PersonalBlueprintBatchFailureE2eTest`, `BlueprintCategoryE2eTest` |
| [UC-42 — Admin: Systemeinstellungen, Audit-Log & Adminseiten-Smoke](UC-42-admin-einstellungen-audit-log.md) | `e2e` | `AdminSettingsInPlaceE2eTest`, `AuditLogE2eTest`, `AdminPagesSmokeE2eTest`, `AdminMaterialCreateInPlaceE2eTest`, `CatalogueListSearchInPlaceE2eTest`, `MaterialAliasEmptyStateInPlaceE2eTest`, `AdminPatchChangePreviewE2eTest` |
| [UC-43 — Ingest-Übergabe aus dem Desktop-Extractor (Ein-Klick-Handoff)](UC-43-ingest-uebergabe.md) | `e2e` | `IngestHandoffE2eTest` |
| [UC-44 — Barrierefreiheit & Layout je Geräteklasse](UC-44-barrierefreiheit-touch-layout.md) | `browser-sensitive`, `e2e`, `smoke` | `AccessibilitySmokeE2eTest`, `TouchClassLayoutE2eTest`, `FilterPopoverBottomSheetE2eTest`, `OverflowMenuViewportE2eTest`, `DialogA11yE2eTest`, `RowLinkHitAreaE2eTest`, `WrapActionsLayoutE2eTest`, `FilterResetTouchTargetE2eTest`, `SiteChromeScrollPaddingE2eTest`, `PageFooterE2eTest`, `CandidateListLayoutE2eTest`, `LongContentLayoutE2eTest`, `FilterPanelLayoutE2eTest` |
| [UC-45 — UI-Regressionen: Zurück-Cache, Formulare, Picker, Zahlenfelder & Datum/Zeit-Layout](UC-45-ui-regressionen-formular-navigation.md) | `browser-sensitive`, `e2e` | `BfcacheRefreshE2eTest`, `ComboboxBlurRestoresValueE2eTest`, `MissionDatetimeSplitLayoutE2eTest`, `UnsavedChangesGuardE2eTest`, `PickerSessionLossE2eTest`, `MissionUserAutocompleteOverflowE2eTest`, `NumberFieldLocaleE2eTest`, `AppVersionNoticeE2eTest`, `FragmentSwapPressE2eTest` |
| [UC-46 — Austausch: Device-Login, Sync über das Gateway, Rücknahme & Trennen](UC-46-austausch-rundlauf.md) | `browser-sensitive`, `e2e` | `ExchangeRoundTripE2eTest`, `AdminExchangeClientsE2eTest` |
| [UC-47 — Austausch: Installationen trennen, neu verbinden, Kontoabgleich, Korpus, Bestätigung, Sperre & Austritt](UC-47-austausch-verbindungen-sync-austritt.md) | `browser-sensitive`, `e2e` | `ExchangeConnectionsE2eTest`, `ExchangeSyncE2eTest`, `ExchangeDepartureE2eTest` |
| [UC-48 — Schiffsliste importieren: Auswahl im Ergebnis](UC-48-hangar-import-auswahl.md) | `e2e` | `HangarImportChoiceE2eTest`, `HangarImportLoanerChoiceE2eTest` |
| [UC-49 — Job Order: Geld- und Materialbeiträge im gemeinsamen Arbeitsbereich](UC-49-job-order-geld-beitraege-arbeitsbereich.md) | `e2e` | `JobOrderMoneyE2eTest`, `JobOrderBankMoneyE2eTest`, `JobOrderSharedWorkspaceE2eTest`, `MaterialContributionE2eTest`, `JobOrderClientOriginE2eTest` |
| [UC-50 — Dashboard: Startboard, Widgets & Admin-Board](UC-50-dashboard.md) | `e2e` | `DashboardE2eTest`, `DashboardSupplyNeedsE2eTest`, `AdminDashboardE2eTest` |
| [UC-51 — Navigation: Menü, Schnellzugriff, Personalisierung & Tastenkürzel](UC-51-navigation-schnellzugriff.md) | `browser-sensitive`, `e2e` | `NavigationE2eTest`, `QuickAccessSearchE2eTest`, `NavigationPersonalisationE2eTest`, `NavigationOrderE2eTest`, `NavigationTabBarE2eTest`, `NavigationStartPageE2eTest`, `NavigationDataTabGateE2eTest`, `NavigationShortcutsE2eTest` |
| [UC-52 — Bedarf & Spenden: Bedarfe, Zusagen, Empfang & Statistik](UC-52-bedarf-spenden.md) | `browser-sensitive`, `e2e` | `SupplyPledgeReceiveE2eTest`, `SupplyIncomingUnitSwitchE2eTest`, `SupplyStatsLiveE2eTest`, `SupplyItemPickerE2eTest`, `SupplyNeedsTableLayoutE2eTest` |
| [UC-53 — Ankauf: Partner, Deal, Bankanfrage & Forumsbericht](UC-53-ankauf.md) | `browser-sensitive`, `e2e` | `PurchasingDealFlowE2eTest`, `PurchasingReportForumCopyE2eTest` |
| [UC-54 — Spieldaten-Katalog: P4K-Importbericht & Quellanreicherung](UC-54-spieldaten-katalog-p4k-anreicherung.md) | `browser-sensitive`, `e2e` | `P4kImportReportE2eTest`, `CatalogueEnrichmentE2eTest`, `P4kCorrectionsE2eTest` |
| [UC-55 — Restore an unsaved form in the same tab](UC-55-form-drafts.md) | `browser-sensitive`, `e2e` | `BankDialogDraftE2eTest`, `BankManageDialogDraftE2eTest`, `HangarDialogDraftE2eTest`, `JobOrderCreateDraftE2eTest`, `JobOrderHandoverDraftE2eTest`, `MemberEditDraftE2eTest`, `MissionDialogDraftE2eTest`, `MissionEditDraftE2eTest`, `OperationDialogDraftE2eTest`, `PersonalInventoryDialogDraftE2eTest`, `ProfileDraftE2eTest`, `PurchasingDialogDraftE2eTest`, `RefineryOrderEditDraftE2eTest`, `SupplyDialogDraftE2eTest` |
| [UC-56 — Sternenkarte](UC-56-sternenkarte.md) | `browser-sensitive`, `e2e` | `StarmapE2eTest`, `StarmapFocusFrameE2eTest`, `StarmapMeasuringE2eTest` |
| [UC-57 — Loadouts: anlegen, bearbeiten, teilen & im Einsatz wählen](UC-57-loadouts.md) | `browser-sensitive`, `e2e` | `ShipLoadoutsE2eTest`, `ShipLoadoutTypingE2eTest`, `LoadoutSharingE2eTest` |
| [UC-58 — Handelsrouten: planen, teilen, bewerten & fliegen](UC-58-handelsrouten.md) | `browser-sensitive`, `e2e` | `TradeRoutesE2eTest`, `TradeFlightE2eTest`, `RouteMarksLayoutE2eTest` |

### Ad-hoc-Prüfharnische (kein Use Case)

| Dokument | JUnit-Tags | Testklassen |
| --- | --- | --- |
| [Screenshots](harnesses.md#screenshots) | `e2e` | `BlueprintsMockupCheckE2eTest`, `ItemsMockupCheckE2eTest`, `MissionDesignFixesCheckE2eTest`, `MissionTabsMockupCheckE2eTest` |

### Messharnisch (kein Use Case)

| Dokument | JUnit-Tags | Testklassen |
| --- | --- | --- |
| [Ressourcenprofil](harnesses.md#ressourcenprofil) | `asset-profile` | `FrontendAssetProfileE2eTest` |

### Werkzeuge der Suite (kein Use Case)

| Dokument | JUnit-Tags | Testklassen |
| --- | --- | --- |
| [Proxy für WebKit](harnesses.md#proxy-für-webkit) | `e2e` | `LoopbackHostProxyE2eTest` |

<!-- END generated E2E index -->

## Gemeinsamer Rahmen

**Akteur.** Sofern nicht anders genannt, ist der Akteur der synthetische Test-User `test-admin` (Keycloak) mit der ADMIN-Rolle und — über den Seeder — einer Mitgliedschaft in der IRIDIUM-Staffel; staffel-gescopte Aktionen (Einsatz, Schiff, Refinery Order) verlangen sie. `test-officer` ist reines Mitglied; Offizier-Rechte entstehen erst durch einen Leitungsposten, den die Suiten über `BackendSeeder.assignStaffelleiterSeat` setzen. Weitere Wegwerf-Nutzer (`test-member`, `test-officer`, `test-bank-*`, `test-bereich`, `test-norole`, die Austausch-Mitglieder `test-exchange*` …) stehen im Realm-Fixture `frontend/src/e2e/resources/realm-export.e2e.json`. Das Fixture wird erzeugt: `scripts/build-sandbox-realm.py` baut es aus der Basis `scripts/keycloak/test-realm-base.json` (Rollen, die beiden Erstanbieter-Clients, die E2E-Nutzer) und dem Produktions-Provisioner — mit dessen Token- und Sitzungseinstellungen, Login-Theme, Client-Scopes, Gateway-Client und dem Drittanbieter-Client `e2e-exchange-client` ([ADR-0225](../adr/0225-the-e2e-stack-runs-the-sandbox-keycloak-and-the-ingest-gateway.md)). Neue Nutzer kommen in die Basis, danach `python3 scripts/build-sandbox-realm.py`. Seit [ADR-0159](../adr/0159-the-basetool-has-no-anonymous-or-guest-surface.md) gibt es keine anonyme Oberfläche mehr; ohne Anmeldung rendern nur Startseite und Rechtsseiten ([UC-12](UC-12-mitgliederbereich.md)).

**Ziel-Modi.** Die Suite ist ziel-agnostisch:

- *Ephemerer Stack* (Default): `E2eStackExtension` baut die App-Images und das Sandbox-Keycloak-Image (SPI und `krt-theme`) und fährt `db-backend-dev`, `db-keycloak-dev`, `keycloak-dev`, `redis-session-dev`, `redis-shared-dev`, `backend-dev`, `frontend-dev` und `ingest-dev` per `docker compose` aus `docker-compose.yml`, `docker-compose.test.yml`, `docker-compose.build.yml` und `docker-compose.e2e.yml` hoch (Wegwerf-Credentials aus `.env.test`), seedet die Vorbedingungen und reißt den Stack danach mit `down --volumes --remove-orphans` ab. Seit ADR-0225 läuft das Ingest-Gateway mit; [UC-46](UC-46-austausch-rundlauf.md) fährt den Austausch darüber.
- *Eigener Stack pro Checkout* (seit 2026-09-23): Ein lokal gebauter Stack taggt seine Images mit `e2e-<Verzeichnis>-<Pfad-Hash>` und läuft unter einem ebenso abgeleiteten Compose-Projektnamen, sodass zwei Checkouts (Worktrees, parallele Agenten) nie dieselben Images, Container, Netze oder Volumes teilen. Vorher trugen alle Checkouts denselben Tag `e2e-local`: Baute ein zweiter Checkout, während der erste noch startete, bootete der erste dessen Image und lief grün gegen fremden Code. Nach dem Hochfahren prüft `ServedBuildCheck`, dass jedes inhaltsgehashte Skript und Stylesheet der Startseite byte-gleich mit diesem Checkout ist, und bricht sonst vor dem ersten Test ab. Ports und Subnetze bleiben fest: Zwei Stacks gleichzeitig scheitern laut („port is already allocated“, „Pool overlaps“); hält ein Container eines anderen Checkouts einen der festen Ports des Dev-Profils (18080, 18081, 11261, 11262, 15432, 15433, 6379, 6380), nennt ihn die Extension vor dem Start, die eigenen Container zählen nicht. Lokal baut die Extension die vier Images vor dem `up` nacheinander, weil vier gleichzeitige Gradle-Builds im Image eine 4-GiB-Docker-VM erschöpfen (`cannot allocate memory`); `up --build` liest danach nur noch den Cache. Der CI-Pfad mit `-Pe2e.prebuilt=true` behält den festen Tag `e2e-local` (ein Runner, ein Checkout, [ADR-0200](../adr/0200-e2e-images-are-built-once-per-run-and-shared-as-an-artifact.md)).
- *Abbruch und Retry beim Hochfahren* (REQ-OPS-056): Läuft ein `docker compose`-Aufruf in sein Zeitlimit oder wird der Thread unterbrochen, beendet `OwnedProcessTree` zuerst den Prozess und alle Nachfahren, die er gestartet hat (höchstens 30 s), und erst dann folgt der nächste Versuch. Fremde Prozesse und die Docker- oder Gradle-Daemons bleiben unberührt. Überlebt ein eigener Prozess die 30 s, gibt es keinen weiteren Versuch; eine Unterbrechung wird nie wiederholt. Jeder Versuch schreibt seine eigenen Logs unter `frontend/build/e2e/` (`compose-up-attempt-1.log`, `compose-logs-attempt-1.log`, …).
- *Vorschau-Stack* (REQ-OPS-057): `./gradlew :frontend:previewStackUp` fährt denselben Stack mit denselben Seeds hoch, lässt ihn aber stehen, damit man eine UI-Änderung angemeldet im Browser ansehen kann. Am Ende gibt der Task die URL und alle Wegwerf-Konten mit Passwort und Rollen aus. `:frontend:previewStackDown` reißt ihn wieder ab. Ablauf und Regeln für Agenten: [`docs/agents/ui-preview.md`](../agents/ui-preview.md).
- *Staging*: Mit gesetztem `E2E_BASE_URL` laufen die Tests gegen ein externes Deployment; Docker wird nicht angefasst, und Tests, die Seed-Daten brauchen, überspringen sich per `assumeTrue(STACK.managesStack())`.

**Daten-Setup.** Die Vorbedingungen werden im `@BeforeAll` hergestellt (nur im ephemeren Modus):

- `BackendSeeder` — über die Backend-REST-API mit Bearer-Token (Keycloak-Password-Grant): Mitgliedschaften, Materialien, Locations, Aufträge, verknüpftes Inventar, Bankkonten usw.
- UEX-Katalog-Snapshot (`uex-catalog-seed.sql`) — per JDBC: Städte, eine refinery-fähige Location, Hersteller, ShipType, Refining Method und ein Terminal. Diese sind normalerweise UEX-synchronisiert und über die Admin-API auf einer frischen DB nicht anlegbar. Weitere JDBC-Seeds des `BackendSeeder` (`seedOrderableItem`, `seedSellableTerminal`) legen bestellbare Items und Verkaufspreise an.
- SQL-Seeds (`frontend/src/e2e/resources/*.sql`) — per JDBC als Datenbank-Superuser, Anweisung für Anweisung (`BackendSeeder.seedSql`). Der Stack meldet zuerst die Konten aus `E2eStackSeed.ACCOUNT_ROLES` an, speichert ihre Rollen und spielt dann die Skripte aus `E2eStackSeed.SQL_SEEDS` in dieser Reihenfolge ein (`uex-catalog-seed.sql`, `supply-e2e-seed.sql`, `purchasing-e2e-seed.sql`); jedes weitere Skript spielt die Testklasse ein, die es braucht, und das auch mehrfach. Ein Skript, das nicht mehr zum migrierten Schema passt, lässt schon `:backend:test` scheitern: `E2eSeedSchemaTest` spielt jede `.sql`-Datei dort auf dieselbe Basis (die `app_user`-Zeilen der Konten und die Skripte aus `SQL_SEEDS`; Rollen und REST-Seeds baut er nicht nach) und ein zweites Mal ein und nennt Skript und Anweisung (REQ-OPS-067). Ein neues Skript braucht dafür keine Änderung am Test; `<name>-update.sql` läuft dort nach `<name>-seed.sql`, und ein `INSERT` oder `UPDATE`, das beim ersten Lauf keine Zeile ändert, gilt als fehlende Vorbedingung. Was `BackendSeeder` außerhalb der Skripte per JDBC schreibt oder liest, steht als feste Anweisung mit gebundenen Werten in `E2eSeedStatement` (`test-support`); `E2eSeedSchemaTest` führt jede davon einmal auf derselben Basis aus.

**Katalog-Caches.** Das Frontend cacht seine Kataloge (Materialien, Locations, Staffeln …) stundenlang (2 h / 6 h je Domäne) und verwirft sie nur bei Änderungen, die *über das Frontend* laufen. Was ein Test am Backend vorbei per API seedet, fehlt deshalb in jedem Picker, dessen Katalog vorher schon eine andere Klasse gerendert hat. Seit 2026-09-25 gilt: **Was ein Formular-Picker anbieten muss, seedet `E2eStackExtension` vor dem ersten Seitenaufruf** (die Refinery-Materialien in `PICKER_MATERIAL_*`, die Profit-Freigabe der IRIDIUM-Staffel, das bestellbare Item) — nicht die Testklasse, die es auswählt. Bis dahin seedeten drei Refinery-Klassen die Materialien der jeweils anderen mit und hofften, dass eine von ihnen vor der ersten Create-Seite der Suite läuft; die Dialog-Tour (`DialogA11yE2eTest`), die jede Seite rendert, riss das auf und musste vorübergehend an vorletzter Stelle laufen. Diese Reihenfolge-Abhängigkeit ist wieder entfernt.

**Reihenfolge.** Die Klassen laufen nacheinander auf demselben Stack; `junit-platform.properties` wählt `ClassOrderer.OrderAnnotation`, und `TouchClassLayoutE2eTest` läuft bewusst als letzte ([UC-44](UC-44-barrierefreiheit-touch-layout.md)) — die einzige feste Position. Tests, die globale Zustände ändern (etwa der Bank-Wipe), verlassen sich darauf.

**Shards.** `-Pe2e.shard=<index>/<total>` führt nur einen Teil der Klassen aus: `TestShardFilter` (aus `test-support`, für das `e2e`-Source-Set unter `META-INF/services` registriert) behält eine Klasse, wenn der Hash ihres voll qualifizierten Klassennamens den Shard trifft; eine verschachtelte Klasse läuft im Shard ihrer äußeren. Die Shards `1/n` bis `n/n` laufen zusammen jede Klasse genau einmal, jeder auf einem eigenen Stack. In einem Shard läuft `TouchClassLayoutE2eTest` weiterhin als letzte, sieht aber nur die Zeilen, die die Flows desselben Shards angelegt haben (REQ-OPS-066, ADR-0425).

**Zeitlimit je Test.** `junit-platform.properties` begrenzt jede Testmethode auf drei Minuten (`junit.jupiter.execution.timeout.testable.method.default`); im Debugger gilt das Limit nicht. Läuft ein Test länger, unterbricht JUnit seinen Thread, und Playwright bricht einen Aufruf, auf den der Browser nie antwortet, mit einer `PlaywrightException` ab. Ohne Limit hängt der ganze Shard bis zum 45-Minuten-Timeout des Jobs, ohne den hängenden Test zu nennen. Die längste reguläre Methode ist die Dialog-Tour `DialogA11yE2eTest.everyDialogFollowsTheContract` (bis etwa 4,5 Minuten auf WebKit); sie trägt ein eigenes `@Timeout` von acht Minuten. Alle anderen bleiben unter 70 Sekunden. Eine neue Methode, die länger als drei Minuten braucht, bekommt ebenso ein eigenes `@Timeout`.

**Nach einem Formular-Submit.** `E2eSupport.awaitFormPost` (und damit `clickSubmit`) kehrt erst zurück, wenn die Zielseite des Submits im Hauptframe übernommen ist und `load` gefeuert hat — nicht schon, wenn ihre Antwort eintrifft. Bis 2026-10-03 reichte die Antwort; eine direkt folgende `E2eSupport.navigate` überholte dann die noch ladende Zielseite. WebKit brach diese Navigation regelmäßig ab (`JobOrderCreateE2eTest`, `RefineryOrderCreateE2eTest`, `RefineryImportE2eTest`; der Retry fing es auf), und vereinzelt hing sie etwa 22 s und der Browser-Kontext verlor danach **alle** Cookies — Frontend-Session und Keycloak-SSO zugleich. Der Retry landete dann auf `/?error` (`JobOrderProductionE2eTest`, drei WebKit-Zellen am 2026-10-02/03). Ein serverseitiger Session-Verlust sieht anders aus: Bleibt das Keycloak-Cookie, holt die stille SSO-Anmeldung die Session zurück und die Seite landet auf `?continue`. `navigate` protokolliert seitdem bei jedem Abbruch die Dauer, die eigentliche Fehlermeldung und einen Cookie-Verlust des Kontexts.

**Kopfleiste und Footer beim Klicken.** Jede Seite reserviert die Kopfleiste, den fixierten Footer und die Tab-Leiste als `scroll-padding-block` der Wurzel (REQ-UI-041). Playwrights Scroll vor einem Klick hält sich in Chromium, Firefox und WebKit daran; ein Klickziel landet frei, und ein Test blendet den Footer nicht aus. Ein fixiertes Popup lässt sich nicht freiscrollen; es platziert sich selbst im freien Band (`krt-free-band.js`, UC-13).

**Cookie-Verlust nach dem Login (WebKit).** Derselbe Verlust trifft auch die erste Navigation direkt nach `E2eSupport.login`, ohne Formular-Submit davor: WebKit bricht sie mit `WebKit encountered an internal error` ab oder hängt bis zum 45-s-Timeout, und der Kontext hat danach keine Cookies mehr. Das Frontend hat die Seite da bereits mit 200 ausgeliefert und meldet keine Abmeldung; die Session lebt serverseitig weiter. Zwischen 2026-10-03 und 2026-10-09 scheiterte das sechsmal in fünf Klassen, jedes Mal auf WebKit: `SpecialCommandE2eTest`, `AuditLogE2eTest`, `BankOrgUnitRequestsE2eTest` (zweimal), `BankBookingE2eTest` und `BankAdminResetE2eTest`. Seit 2026-10-10 legt `navigate` vor jedem Versuch eine Kopie der Cookies an und setzt sie nach einem Versuch wieder ein, der den Kontext komplett geleert hat (`restoreLostCookieJar`). Der Retry läuft also mit der Session, die der Server noch hält. `NavigateCookieJarRestoreE2eTest` prüft das: Ein geleerter Kontext verliert die Session, ein wiederhergestellter hat sie wieder.

**Treiberabsturz im Keycloak-Umweg (WebKit, Linux).** Startet eine Seite, die schon ein Dokument geladen hat, eine Navigation, deren Weiterleitungen über Keycloak und zurück laufen (die stille SSO-Anmeldung mit `prompt=none`), wechselt WebKit unter Linux zweimal in einen zwischengespeicherten Web-Prozess, bevor der erste Wechsel übernommen ist. Der Playwright-Treiber stürzt dann mit `Assertion error` in `_WKPage._onTargetCreated` ab ([microsoft/playwright#43067](https://github.com/microsoft/playwright/issues/43067)), und jeder weitere Aufruf der Klasse scheitert mit `Playwright connection closed`. Mit Playwright 1.65 (WebKit 2388) traf das jede WebKit-Zelle in `AnonymousSurfaceE2eTest`. Die erste Navigation einer frischen Seite folgt denselben Weiterleitungen ohne Prozesswechsel. Ein Test, der den anonymen Weg in den Login beobachtet, öffnet deshalb jede Probe in einem eigenen Kontext oder prüft nur die erste Weiterleitung per `E2eSupport.assertLoginRedirect`.

**Lokale Läufe unter Windows.** Ein vollständiger Lauf öffnet sehr viele Verbindungen; eine einzelne Navigation kann dann mit `net::ERR_NO_BUFFER_SPACE` scheitern (Socket-Puffer des Hosts erschöpft). Das ist kein Befund der App: den betroffenen Test einzeln wiederholen.

**Browser und Geräteklassen.** Chromium (Default), Firefox und WebKit — wählbar via `-Pe2e.browser`. Alle drei laufen lokal ohne Eintrag in der Hosts-Datei: Chromium und Firefox bilden `host.docker.internal` beim Start selbst auf `127.0.0.1` ab, für WebKit startet die Suite einen kleinen Proxy (`LoopbackHostProxy`). `-Pe2e.layoutDevices=<BxH>,…` beschränkt den Layout-Sweep auf die genannten Geräteklassen; ohne die Angabe misst er alle sechs. `-Pe2e.tag=browser-sensitive` führt nur die Tests aus, deren Ergebnis von der Engine abhängt (`@Tag("browser-sensitive")`): gemessene Geometrie, Touch, Zeiger und Tastatur, Cookies und Navigation, native Formularfelder, Zwischenablage, Skript-Ladefolge. Wann ein Test das Tag bekommt, steht in [`docs/agents/testing.md`](../agents/testing.md).

**Ausführen.**

```bash
./gradlew :frontend:e2eTest                           # alle Klassen mit @Tag("e2e")
./gradlew :frontend:e2eTest -Pe2e.browser=firefox     # andere Engine
./gradlew :frontend:e2eTest --tests "*MissionCreate*" # eine einzelne Klasse
./gradlew :frontend:e2eTest -Pe2e.shard=1/2           # die erste Hälfte der Klassen, wie ein CI-Job
./gradlew :frontend:e2eTest -Pe2e.browser=webkit -Pe2e.tag=browser-sensitive # wie der WebKit-Job eines Pull Requests
./gradlew :frontend:smokeTest                         # nur @Tag("smoke"): UC-07 und der axe-Scan aus UC-44
```

**CI.** [`e2e.yml`](../../.github/workflows/e2e.yml) läuft einmal täglich (angesetzt 02:37 UTC; GitHub startet geplante Läufe mehrere Stunden später), per `workflow_dispatch` und auf Pull Requests mit dem Label `e2e`, solange der Pull Request kein Entwurf ist. Ein Pull Request belegt vier Jobs: Chromium mit der ganzen Suite in zwei Shards, Firefox und WebKit mit je einem Job für die Tests mit `browser-sensitive` und den Layout-Sweep in `375x812` und `1600x900`. Nachts und manuell läuft auf allen drei Engines alles, je in zwei Shards und mit allen sechs Geräteklassen, also in sechs Jobs (REQ-OPS-027, REQ-OPS-066, ADR-0498). Jeder Job hat seinen eigenen Stack. Seit 2026-09-22 baut ein vorgelagerter Job `build-stack` die Backend- und Frontend-Images — seit ADR-0225 auch das Ingest- und das Sandbox-Keycloak-Image, parallel zu den beiden anderen — **einmal** pro Lauf und reicht sie als Artefakt an alle Jobs weiter; seit ADR-0317 mit einem Layer-Cache auf GHCR (`basetool-e2e-cache`), den alle Läufe lesen und nur der Nacht- oder ein manueller Lauf auf `main` (Job `build-stack-main`) schreibt, dazu `e2e-image-cache.yml` bei jedem Push auf `main`, der eine Build-Datei ändert; auf Pull Requests, die `docker/app/` nicht ändern, ohne AOT-Cache (`AOT_TRAINING=false`), sonst wie ausgeliefert; jeder Job lädt sie mit `docker load`, startet den Stack mit `-Pe2e.prebuilt=true` (also `docker compose up --no-build`) und installiert nur die eigene Browser-Engine (`-Pe2e.browser`). Lokal ohne `-Pe2e.prebuilt` baut `E2eStackExtension` die Images wie bisher selbst. [`e2e-smoke.yml`](../../.github/workflows/e2e-smoke.yml) läuft nur per `workflow_dispatch` gegen Staging und nur, wenn die Repository-Variable `E2E_BASE_URL` gesetzt ist; der nächtliche Zeitplan ist geparkt, bis es einen Staging-Host gibt (die Anleitung zum Wiedereinschalten steht im Workflow).

## Use-Case-Schema

Jedes Dokument folgt demselben Schema: **Akteur**, **Vorbedingungen**, **Auslöser**, **Hauptablauf**, **Erwartetes Ergebnis** und **Sonderfälle & Lehren** — letztere halten die CI-, Timing- und Tenancy-Eigenheiten fest, die der jeweilige Flow beim Aufbau aufgedeckt hat. Ein Use Case mit mehreren Testklassen gliedert seinen Hauptablauf in Abschnitte je Klasse.

Pflege jede Testklasse an genau einer Stelle: als Quelllink in der Zeile **Testklasse** eines Use Cases oder in dessen Szenariotabelle. Die [Rollenreferenz](rollen-und-scope.md) und die [Diagnosewerkzeuge](harnesses.md) dokumentieren ihre Klassen ebenso. **Indexgruppe** steuert die Gruppierung, die JUnit-Tags kommen aus dem Java-Quelltext. Erzeuge die Übersicht nach einer Änderung mit `python3 .github/scripts/check_e2e_docs.py --write`. Ohne `--write` prüft das Skript die Zuordnung und den Stand der Übersicht.
