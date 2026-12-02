# UC-09 — Handover staffel-übergreifend (Material von B, Empfänger ggf. dritte Staffel)

|                |                                                                                                                                          |
|----------------|------------------------------------------------------------------------------------------------------------------------------------------|
| **Indexgruppe** | Rollen, Mandanten & staffel-/SK-übergreifend |
| **Tag**        | `e2e`                                                                                                                                    |
| **Testklasse** | [`CrossStaffelHandoverE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/CrossStaffelHandoverE2eTest.java) |
| **Basis-Flow** | [UC-06](UC-06-job-order-handover.md) · Vorbedingung: [UC-08](UC-08-job-order-staffel-uebergreifend.md)                                   |

## Akteur

`test-officer` holds the Staffelleiter seat in IRIDIUM (squadron A). The linked stock belongs to squadron B.

## Vorbedingungen

Wie [UC-08](UC-08-job-order-staffel-uebergreifend.md), nur im ephemeren Modus per REST geseedet: Staffel B „E2E Handover B" mit `test-member` (zugleich Mitglied von IRIDIUM), ein Job Order von IRIDIUM und ein von `test-member` an ihn verknüpfter, damit B-besessener Lagereintrag.

## Auslöser

Das von Staffel B beigesteuerte Material wird übergeben — optional an Staffel B als Empfänger-Staffel.

## Hauptablauf

1. `test-officer` öffnet `/orders/{id}?tab=handovers` und das Handover-Modal (`order-handover-open`); der Test wartet auf den Lazy-Fetch des verknüpften Inventars.
2. Zeile hinzufügen, den **B-besessenen** Lagereintrag wählen, Menge 40.
3. Übergabezeit (`.date-part` / `.time-part`) und Empfänger (`#recipientHandle` = „E2E CrossStaffel Recipient") setzen; bietet `#recipientSquadron` die Staffel B an, wird sie gewählt, sonst bleibt das Feld leer.
4. `window.__krtNoReload` setzen und über `order-handover-submit` absenden.

## Erwartetes Ergebnis

- Die Übergabe erscheint **in place** als `order-handover-row` mit dem Empfänger (das beweist auch die Persistenz), und der Reload-Marker ist noch gesetzt — die Material-Übergabe tauscht die Abschnitte per AJAX (#575), ohne Post/Redirect/Get.
- Die Übergabe eines fremd-besessenen Eintrags wird also von einem Officer der anderen Staffel angenommen. Die Ausbuchungsmengen prüft dieser Test nicht; das tut [UC-06](UC-06-job-order-handover.md) für den Ein-Staffel-Fall.

## Sonderfälle & Lehren

- The handover requires `jobOrderAccessPolicy.canFulfillJobOrder` for the order. The stock must be linked to that order and may belong to a different unit. A stock entry that is no longer linked is refused.
- **`recipientSquadron`** erfasst die Heimat-Staffel des Empfängers (Freitext-Handle + optionale Staffel-Auswahl) — so ist der Drei-Staffel-Fall (A bestellt, B liefert, C empfängt) dokumentierbar.
- **Concurrency/409:** Der Handover dekrementiert Inventar **und** offene Auftragsmenge in einer Transaktion (`*WithinTransaction`-Pattern); Bulk-Unlinks laufen einmalig nach der Schleife (sonst detachte Entities → 409).
