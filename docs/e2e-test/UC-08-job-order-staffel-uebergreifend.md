# UC-08 — Job Order staffel-übergreifend (Staffel A bestellt, Staffel B liefert)

|                |                                                                                                                                          |
|----------------|------------------------------------------------------------------------------------------------------------------------------------------|
| **Indexgruppe** | Rollen, Mandanten & staffel-/SK-übergreifend |
| **Tag**        | `e2e`                                                                                                                                    |
| **Testklasse** | [`CrossStaffelJobOrderE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/CrossStaffelJobOrderE2eTest.java) |
| **Basis-Flow** | [UC-03](UC-03-job-order-anlegen.md) · Scope-Regeln: [Rollen & Scope](rollen-und-scope.md)                                                |

## Akteure

- **`test-officer`** holds the Staffelleiter seat in IRIDIUM (squadron A) and drives the browser.
- **`test-member`** (KRT Member, Mitglied einer frisch angelegten Staffel B „E2E JobOrder B" **und** von IRIDIUM) — Besitzer des verknüpften Lagereintrags; wird nur per REST verwendet.

## Vorbedingungen

Nur im ephemeren Modus per REST geseedet (`STACK.managesStack()`):

- Staffel B (`createSquadron`), der Staffelleiter-Sitz von `test-officer` in IRIDIUM und die Mitgliedschaften von `test-member` in B und IRIDIUM (`assignTwoStaffelMemberships`).
- Ein Job-Order-Material und eine Location.
- Ein Job Order mit IRIDIUM als bearbeitender und anfragender Einheit (`createJobOrder`).
- Ein Lagereintrag, den `test-member` **mit `jobOrderId` = diesem Auftrag** und Staffel B als besitzender Einheit anlegt (`createInventoryItemForJobOrderOwnedBy`).

## Auslöser

Staffel A will einen Auftrag erfüllen, zu dem Staffel B Material beigesteuert hat.

## Hauptablauf

1. **Auftragskontext (UI):** `test-officer` meldet sich an, öffnet `/orders/{id}?tab=handovers` und das Handover-Modal (`order-handover-open`); der Test wartet auf den Lazy-Fetch des verknüpften Inventars und fügt eine Zeile hinzu (`#add-handover-item-btn`).
2. **Lager-View (API):** `GET /api/v1/inventory/material/{materialId}` einmal als `test-member`, einmal als `test-officer`.

## Erwartetes Ergebnis

- Im Auftragskontext bietet das Dropdown `items[0].inventoryItemId` genau den B-besessenen Eintrag an — A kann den Auftrag damit erfüllen.
- B's eigene Lager-View listet den Eintrag (Vorbedingung, per `assumeTrue`).
- A's Lager-View listet ihn **nicht** — kein Leck aus dem Auftragskontext in die staffel-gescopte Lager-Ansicht.

## Sonderfälle & Lehren

- Order readers can see its linked stock across unit boundaries. The separate Lager view still enforces its own unit scope.
- The fixture gives `test-member` membership in the requesting unit A and stamps the linked stock on B. IRIDIUM is part of the active Profit hierarchy and is both requester and processor here. See [UC-18](UC-18-job-order-mandanten-sichtbarkeit.md) for readership and [shared order rights](../specs/orders-core.md) for eligible unit pairs.
