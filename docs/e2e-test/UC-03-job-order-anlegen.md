# UC-03 — Job Order anlegen

|                |                                                                                                                              |
|----------------|------------------------------------------------------------------------------------------------------------------------------|
| **Indexgruppe** | Grund-Flows |
| **Tag**        | `e2e`                                                                                                                        |
| **Testklasse** | [`JobOrderCreateE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/JobOrderCreateE2eTest.java) |

## Akteur

The default actor is `test-admin`, with IRIDIUM membership and permission to create the requested order.

## Vorbedingungen

- Eingeloggte Session (UC-01).
- IRIDIUM-Mitgliedschaft geseedet (`ensureIridiumMembership`).
- Ein job-order-fähiges Material angelegt (`ensureJobOrderMaterial`, `isJobOrder=true`) — das Material-Dropdown des Formulars listet nur solche.

## Auslöser

Der User öffnet das Job-Order-Anlegen-Formular `/orders/create`.

## Hauptablauf

1. Navigiere zu `/orders/create`.
2. Wähle die **bearbeitende** Einheit (`#responsibleOrgUnitId` → IRIDIUM; nur profit-eligible) und die **anfragende** Einheit (`#requestingOrgUnitId` → IRIDIUM).
3. Fülle den Kontakt-Handle (`#handle`).
4. Wähle in der Materialzeile das Material (`order-material-select`) und die Menge (`order-material-amount`).
5. Submit über `order-submit`.

## Erwartetes Ergebnis

A successful POST opens `/orders/{id}` and shows the submitted contact handle. The managed-stack test verifies the ID and handle via the backend. The order also appears in the list under the same ID.

## Sonderfälle & Lehren

- A writer for the requesting or responsible unit can create an order. The responsible unit must belong to the active Profit hierarchy. See [shared order rights](../specs/orders-core.md) and [UC-18](UC-18-job-order-mandanten-sichtbarkeit.md).
- Das Material-Dropdown ist auf `isJobOrder=true` gefiltert; deshalb wird ein eigens geseedetes Job-Order-Material gewählt.
