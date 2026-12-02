# UC-18 — Job-Order Mandanten-Sichtbarkeit (wer sieht was)

|                |                                                                                                                                |
|----------------|--------------------------------------------------------------------------------------------------------------------------------|
| **Indexgruppe** | Rollen, Mandanten & staffel-/SK-übergreifend |
| **Tag**        | `e2e`                                                                                                                          |
| **Testklasse** | [`JobOrderTenancyE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/JobOrderTenancyE2eTest.java) |
| **Basis-Flow** | [Rollen & Scope](rollen-und-scope.md) · [REQ-ORDERS-052, REQ-ORDERS-053](../specs/orders-core.md)                 |

## Actors and preconditions

On the isolated stack, the seeder moves squadron B and a special command into Profit. `test-officer` leads B. `test-member` belongs to squadron C outside Profit. The admin creates three orders for the assertions below.

## Flow and expected result

| Actor | Browser action | Expected result |
|---|---|---|
| Profit member in B | Open `/orders?status=OPEN`. | Both the foreign IRIDIUM order and the special command’s order appear. |
| Member of C | Open `/orders`. | The order requested by C appears. The unrelated special-command order and the create form are absent. |
| Member of C | Navigate directly to that unrelated order. | The browser returns to the list containing C’s request. |

The assertions use the seeded order IDs so other test records can coexist. For edit, delete and handover controls, see the [role and scope reference](rollen-und-scope.md).
