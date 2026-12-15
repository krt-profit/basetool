# UC-55 — Restore an unsaved form in the same tab

| | |
| --- | --- |
| **Indexgruppe** | Weitere Bereiche |
| **Tag** | `e2e` · [REQ-FE-041](../specs/frontend-ajax-mutations.md#req-fe-041--a-form-keeps-unsaved-input-as-a-tab-scoped-draft-and-offers-it-back) |

## Actor and preconditions

Use the isolated E2E stack and the seeded account permitted to edit the form under test. Each class prepares its records and opens the corresponding page.

## Flow and expected result

Enter values without submitting and reload the tab. Accept the offered draft and check the restored fields before saving. For a version conflict, make the peer edit after filling the form and before restoring it. The individual cases cover the following outcomes.

| Test class | Scenario |
|---|---|
| [`BankDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/BankDialogDraftE2eTest.java) | Closing a movement dialog keeps the amount and note. Booking or discarding clears the draft. |
| [`BankManageDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/BankManageDialogDraftE2eTest.java) | Account type and org unit are restored together, as are both holders in a transfer. |
| [`HangarDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/HangarDialogDraftE2eTest.java) | A new ship survives closing the dialog. Editing an existing ship creates no draft. |
| [`JobOrderCreateDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/JobOrderCreateDraftE2eTest.java) | Material rows survive reload. Restoring an item order also restores item mode and the blueprint-derived quality. |
| [`JobOrderHandoverDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/JobOrderHandoverDraftE2eTest.java) | A material handover rebuilds its inventory row. An item handover restores the entered amount. |
| [`MemberEditDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/MemberEditDraftE2eTest.java) | A changed member record is reported on restore. The stale edit is refused on save. |
| [`MissionDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/MissionDialogDraftE2eTest.java) | Restores the finance entry and its expense choice, a participant or a unit. |
| [`MissionEditDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/MissionEditDraftE2eTest.java) | A peer edit in another section survives alongside the restored edit. A same-section edit causes a conflict. The seeded name wraps the mission head, and the draft is restored starting from the end of the page, so the restore click must clear the pinned areas (REQ-MISSION-038). |
| [`OperationDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/OperationDialogDraftE2eTest.java) | Restores the new operation and clears its draft after saving. |
| [`PersonalInventoryDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/PersonalInventoryDialogDraftE2eTest.java) | Restores an inventory entry with its selected location. |
| [`ProfileDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/ProfileDraftE2eTest.java) | Offers only the edited profile section and refuses to overwrite a newer version. |
| [`PurchasingDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/PurchasingDialogDraftE2eTest.java) | Restores a new partner. Editing an existing partner creates no draft. |
| [`RefineryOrderEditDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/RefineryOrderEditDraftE2eTest.java) | Restores unsaved edits and refuses a stale save after a peer update. |
| [`SupplyDialogDraftE2eTest`](../../frontend/src/e2e/java/de/greluc/krt/profit/basetool/frontend/e2e/SupplyDialogDraftE2eTest.java) | Restores a new need or pledge. Saving the need clears its draft. |
