/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

/* global hangarI18n, hangarConflict */

import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { assignFormAction, safeSameOriginUrl } from '/js/kernel/safe-url.js';
import { releaseUnsavedChanges, resetUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { setDraftKey } from '/js/kernel/krt-drafts.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { bindShipTypePicker } from '/js/hangar/ship-type-picker.js';
import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import {
    createShipSelection,
    formatMessage,
    loanerUnitContext,
    presetUnitSelect,
    reportBulkUnitOutcome,
} from '/js/hangar/ship-unit-change.js';
import { bindLoanerDialog } from '/js/hangar/loaner-dialog.js';
import { bindLoanerVisibility } from '/js/hangar/loaner-visibility.js';
import { bindOriginField, bulkChangeOrigin } from '/js/hangar/ship-origin.js';
import { bindConceptShipType } from '/js/hangar/ship-concept.js';
import { initHangarImport } from '/js/hangar/hangar-import.js';

/** The draft key of the ship dialog while it adds a ship (REQ-FE-041). */
const SHIP_DRAFT_KEY = 'hangar-ship';

document.addEventListener('DOMContentLoaded', () => {
    const modal = document.getElementById('ship-modal');
    const closeBtn = document.querySelector('.close-ship-modal');
    const form = /** @type {HTMLFormElement} */ (document.getElementById('ship-form'));
    const modalTitle = /** @type {HTMLElement} */ (document.getElementById('modal-title'));
    const filterForm = /** @type {HTMLFormElement | null} */ (
        document.getElementById('hangar-filter-form')
    );

    /**
     * Looks up a control of the ship form by id; the ship form always renders them.
     *
     * @param {string} id the element id
     * @returns {HTMLInputElement} the control
     */
    function shipField(id) {
        return /** @type {HTMLInputElement} */ (document.getElementById(id));
    }

    function currentListUrl() {
        const query = new URLSearchParams(window.location.search).toString();
        return `/hangar${query ? `?${query}` : ''}`;
    }

    const hangarResults = document.getElementById('hangar-results');
    const hangarTopic = hangarResults ? hangarResults.dataset.liveSyncTopic || '' : '';

    const hangarSections = krtPageSections.create({
        topicClass: 'HANGAR_OWN',
        sections: { ships: { container: '#hangar-results' } },
        pageUrl: currentListUrl,
        topic: hangarTopic,
        receiver: { coalesceMs: 1500 },
    });

    function afterHangarWrite() {
        hangarSections.refresh('ships');
    }

    /**
     * Shows the hint with the number of ships of unknown origin, or hides it when there are none
     * (REQ-HANGAR-017).
     *
     * @param {number | null} unknown the count, null when it could not be read
     */
    function syncOriginHint(unknown) {
        const hint = document.getElementById('hangar-origin-hint');
        if (!hint) return;
        if (unknown === null || unknown === 0) {
            hint.hidden = true;
            return;
        }
        hint.textContent = formatMessage(hangarI18n.originHintTemplate, [unknown]);
        hint.hidden = false;
    }

    /**
     * Reads a count the swapped list carries on its stats element.
     *
     * @param {HTMLElement} stats the stats element
     * @param {string} name the data attribute
     * @returns {number | null} the count, null when it could not be read
     */
    function statOf(stats, name) {
        const raw = stats.getAttribute(name);
        return raw === null || raw === '' ? null : Number(raw);
    }

    /**
     * Copies the counts of the filter „Alle · Schiffe · Loaner" the swapped list carries into the
     * filter's segments (REQ-HANGAR-042).
     *
     * @param {HTMLElement} stats the stats element
     */
    function syncKindCounts(stats) {
        if (!filterForm) return;
        [
            ['SHIP', 'data-kind-ship'],
            ['LOANER', 'data-kind-loaner'],
        ].forEach(([value, name]) => {
            const count = statOf(stats, name);
            const input = filterForm.querySelector(`input[name="kind"][value="${value}"]`);
            const label = input ? input.closest('label') : null;
            const badge = label ? label.querySelector('.krt-segmented__count') : null;
            if (badge && count !== null) badge.textContent = String(count);
        });
    }

    /**
     * Shows the number of hidden loaners as the count badge of the switch „Ausgeblendete Loaner
     * zeigen", or hides the badge when there are none (REQ-HANGAR-044).
     *
     * @param {number | null} hidden the count, null when it could not be read
     */
    function syncHiddenCount(hidden) {
        const badge = document.getElementById('hangar-hidden-count');
        if (!badge) return;
        badge.hidden = hidden === null || hidden === 0;
        badge.textContent = String(hidden === null ? 0 : hidden);
        badge.title =
            hidden === null ? '' : formatMessage(hangarI18n.hiddenCountTemplate, [hidden]);
    }

    /**
     * Copies the swapped list's totals into everything outside the list that shows them: the tab
     * count, the readiness counter, which leaves concept ships and hidden loaners out, the origin
     * hint, the kind counts, the hidden-loaner count, the home-location ship count and the enabled
     * state of the two hangar-wide menu entries.
     */
    function syncHangarStats() {
        const stats = document.getElementById('hangar-stats');
        if (!stats) return;
        const total = statOf(stats, 'data-total');
        const fitted = statOf(stats, 'data-fitted');
        const readinessTotal = statOf(stats, 'data-readiness-total');
        syncOriginHint(statOf(stats, 'data-unknown-origin'));
        syncKindCounts(stats);
        syncHiddenCount(statOf(stats, 'data-hidden-loaners'));

        const tabCount = document.getElementById('hangar-tab-count-mine');
        if (tabCount && total !== null) {
            tabCount.textContent = String(total);
        }

        const summary = document.getElementById('hangar-fit-summary');
        if (summary) {
            if (readinessTotal === null || fitted === null || readinessTotal === 0) {
                summary.hidden = true;
            } else {
                summary.textContent = String(hangarI18n.fitSummaryTemplate || '')
                    .replace('{0}', String(fitted))
                    .replace('{1}', String(readinessTotal));
                summary.hidden = false;
            }
        }

        const count = total === null ? 0 : total;
        ['set-home-location-btn', 'delete-all-ships-btn'].forEach((id) => {
            const item = /** @type {HTMLButtonElement | null} */ (document.getElementById(id));
            if (!item) return;
            const empty = count === 0;
            item.disabled = empty;
            if (empty) {
                item.title = item.getAttribute('data-empty-title') || '';
            } else {
                item.removeAttribute('title');
            }
            if (id === 'set-home-location-btn') {
                item.setAttribute('data-ship-count', String(count));
            }
        });
    }

    document.addEventListener('krt:swapped', (e) => {
        const container = e && e.detail ? e.detail.container : null;
        if (container && container.id === 'hangar-results') {
            syncHangarStats();
            renderSelection();
        }
    });

    const insuranceValue = /** @type {HTMLInputElement | null} */ (
        document.getElementById('ship-insurance')
    );
    const insuranceMonths = /** @type {HTMLInputElement | null} */ (
        document.getElementById('ship-insurance-months')
    );
    const insuranceMonthsRow = document.getElementById('ship-insurance-months-row');
    const insuranceKinds = Array.from(
        /** @type {NodeListOf<HTMLInputElement>} */ (
            form.querySelectorAll('input[name="insuranceKind"]')
        ),
    );
    if (insuranceKinds.length) {
        insuranceKinds[0].required = true;
    }

    /**
     * Writes the stored insurance value (0, LTI or a month count) derived from the segmented
     * control and the month field into the hidden form field, and shows the month field only
     * for "Monate".
     *
     * @returns {string} the stored value, or an empty string while it is incomplete
     */
    function syncInsurance() {
        const checked = insuranceKinds.find((radio) => radio.checked);
        const kind = checked ? checked.value : '';
        const months = parseInt(insuranceMonths ? insuranceMonths.value : '', 10);
        let value = '';
        if (kind === 'NONE') {
            value = '0';
        } else if (kind === 'LTI') {
            value = 'LTI';
        } else if (kind === 'MONTHS' && !Number.isNaN(months)) {
            value = String(months);
        }
        if (insuranceMonthsRow) insuranceMonthsRow.hidden = kind !== 'MONTHS';
        if (insuranceMonths) insuranceMonths.required = kind === 'MONTHS';
        if (insuranceValue) insuranceValue.value = value;
        return value;
    }

    /**
     * Preselects the segmented control and the month field from a stored insurance value.
     *
     * @param {string | null} stored the stored value: 0, LTI, a month count, or empty for none
     */
    function setInsurance(stored) {
        const value = stored == null ? '' : String(stored).trim();
        let kind = 'MONTHS';
        if (value === '') {
            kind = '';
        } else if (value === '0') {
            kind = 'NONE';
        } else if (value.toUpperCase() === 'LTI') {
            kind = 'LTI';
        }
        insuranceKinds.forEach((radio) => {
            radio.checked = radio.value === kind;
        });
        if (insuranceMonths) insuranceMonths.value = kind === 'MONTHS' ? value : '';
        syncInsurance();
    }

    insuranceKinds.forEach((radio) => {
        radio.addEventListener('change', () => {
            syncInsurance();
            if (radio.checked && radio.value === 'MONTHS' && insuranceMonths) {
                insuranceMonths.focus();
            }
        });
    });
    if (insuranceMonths) insuranceMonths.addEventListener('input', syncInsurance);

    function openModal() {
        krtModal.open(modal);
    }

    /** Closes the ship dialog without saving; a new ship's input stays as its draft. */
    function closeModal() {
        releaseUnsavedChanges(form);
        krtModal.close(modal);
    }

    /** Closes the ship dialog after a save, which clears its unsaved input and its draft. */
    function closeSavedModal() {
        resetUnsavedChanges();
        krtModal.close(modal);
    }

    if (closeBtn) closeBtn.addEventListener('click', closeModal);

    const deleteModal = document.getElementById('delete-confirm-modal');
    const deleteForm = /** @type {HTMLFormElement | null} */ (
        document.getElementById('delete-confirm-form')
    );
    const closeDeleteBtns = document.querySelectorAll('.close-delete-modal');

    window.addEventListener('click', (e) => {
        if (e.target === modal) closeModal();
        if (deleteModal && e.target === deleteModal) krtModal.close(deleteModal);
    });

    const modalDeleteBtn = /** @type {HTMLElement} */ (document.getElementById('modal-delete-btn'));
    const ownerPickerSlot = document.getElementById('ship-owner-picker-slot');
    const originField = bindOriginField(form);

    /**
     * Shows the "Zuordnen zu" picker in the create dialog only; the unit of an existing ship is
     * changed through its own row action (REQ-HANGAR-009).
     *
     * @param {boolean} visible whether the dialog creates a ship
     */
    function showOwnerPicker(visible) {
        if (!ownerPickerSlot) return;
        ownerPickerSlot.hidden = !visible;
        const select = /** @type {HTMLSelectElement | null} */ (
            ownerPickerSlot.querySelector('select')
        );
        if (select) select.disabled = !visible;
    }

    /**
     * Chooses a ship type in the picker with its manufacturer filter cleared; bound below.
     *
     * @type {(shipTypeId: string, shipTypeName?: string, currentData?: Record<string, string>) =>
     *     void}
     */
    let chooseShipType = () => {};

    /**
     * Applies the concept-ship rule for the chosen type to the dialog; bound below.
     *
     * @type {() => void}
     */
    let syncConceptShip = () => {};

    /**
     * Opens the ship dialog blank, at the member's home location, posting to the clicked button's
     * action.
     *
     * @param {HTMLElement} btn the add button
     */
    function openAddModal(btn) {
        setDraftKey(form, SHIP_DRAFT_KEY);
        modalTitle.textContent = form.getAttribute('data-title-add');
        assignFormAction(form, safeSameOriginUrl(btn.getAttribute('data-action'), form.action));
        shipField('ship-name').value = '';
        chooseShipType('');
        setInsurance('');
        const locationField = shipField('ship-location');
        locationField.value = locationField.getAttribute('data-default-location') || '';
        shipField('ship-fitted').checked = false;
        shipField('ship-version').value = '';
        originField.reset();
        syncConceptShip();
        modalDeleteBtn.hidden = true;
        showOwnerPicker(true);
        openModal();
    }

    /**
     * Opens the ship dialog filled from the clicked button's data attributes.
     *
     * @param {HTMLElement} btn the edit button
     */
    function openEditModal(btn) {
        setDraftKey(form, null);
        modalTitle.textContent = form.getAttribute('data-title-edit');
        assignFormAction(form, safeSameOriginUrl(btn.getAttribute('data-action'), form.action));
        shipField('ship-name').value = btn.getAttribute('data-name') ?? '';
        chooseShipType(
            btn.getAttribute('data-type') ?? '',
            btn.getAttribute('data-type-name') ?? '',
            {
                conceptShip: btn.getAttribute('data-concept-ship') ?? '',
                typeStatus: btn.getAttribute('data-type-status') ?? '',
            },
        );
        setInsurance(btn.getAttribute('data-ins'));
        shipField('ship-location').value = btn.getAttribute('data-loc') || '';
        shipField('ship-fitted').checked = btn.getAttribute('data-fitted') === 'true';
        shipField('ship-version').value = btn.getAttribute('data-version') ?? '';
        originField.show(
            btn.getAttribute('data-origin') || '',
            btn.getAttribute('data-origin-locked') === 'true',
        );
        syncConceptShip();
        const action = /** @type {string} */ (btn.getAttribute('data-action'));
        modalDeleteBtn.setAttribute('data-action', action.replace('/update', '/delete'));
        modalDeleteBtn.hidden = false;
        showOwnerPicker(false);
        openModal();
    }

    krtEvents.on('click', 'hangar-add-ship', openAddModal);
    krtEvents.on('click', 'hangar-edit-ship', openEditModal);

    const unitModal = document.getElementById('ship-unit-modal');
    const unitForm = /** @type {HTMLFormElement | null} */ (
        document.getElementById('ship-unit-form')
    );
    const unitSelect = /** @type {HTMLSelectElement | null} */ (
        document.getElementById('ship-unit-select')
    );
    const unitBulkMessage = document.getElementById('ship-unit-bulk-message');
    const unitLoanerHint = unitModal
        ? /** @type {HTMLElement | null} */ (unitModal.querySelector('[data-loaner-unit-hint]'))
        : null;
    let unitVersion = '';
    let unitCurrent = '';
    /** @type {string[] | null} */
    let bulkShipIds = null;

    /**
     * Opens the "Einheit ändern" dialog preset to the clicked ship's unit (REQ-HANGAR-009).
     *
     * @param {HTMLElement} btn the row's unit button
     */
    function openUnitModal(btn) {
        if (!unitModal || !unitForm || !unitSelect) return;
        assignFormAction(
            unitForm,
            safeSameOriginUrl(btn.getAttribute('data-action'), unitForm.action),
        );
        bulkShipIds = null;
        if (unitBulkMessage) unitBulkMessage.hidden = true;
        if (unitLoanerHint) unitLoanerHint.hidden = !loanerUnitContext([btn]).hint;
        unitCurrent = btn.getAttribute('data-org-unit-id') || '';
        unitVersion = btn.getAttribute('data-org-unit-version') || '';
        presetUnitSelect(unitSelect, unitCurrent, btn.getAttribute('data-org-unit-name') || '');
        krtModal.open(unitModal);
    }

    krtEvents.on('click', 'hangar-change-unit', openUnitModal);

    /**
     * Enables the selection bar's „Ausblenden" and „Einblenden" for a selection; bound below.
     *
     * @type {(picked: HTMLInputElement[]) => void}
     */
    let syncVisibilityButtons = () => {};

    const shipSelection = createShipSelection({
        results: '#hangar-results',
        selectAllId: 'hangar-select-all',
        bar: document.getElementById('hangar-selection-bar'),
        count: document.getElementById('hangar-selection-count'),
        onRender(picked) {
            syncVisibilityButtons(picked);
        },
    });
    const selectedShips = shipSelection.selected;
    const shipChecks = shipSelection.checks;
    const renderSelection = shipSelection.render;

    krtEvents.on('click', 'hangar-clear-selection', () => {
        selectedShips.clear();
        renderSelection();
    });

    /**
     * Opens the "Einheit ändern" dialog for the selected ships, preset to their unit when they all
     * share one and to "Keine Einheit" otherwise (REQ-HANGAR-010).
     */
    function openBulkUnitModal() {
        if (!unitModal || !unitSelect || selectedShips.size === 0) return;
        const picked = shipChecks().filter((c) => selectedShips.has(c.value));
        bulkShipIds = picked.map((c) => c.value);
        const units = new Set(picked.map((c) => c.getAttribute('data-org-unit-id') || ''));
        const shared = units.size === 1 ? picked[0] : null;
        unitCurrent = shared ? shared.getAttribute('data-org-unit-id') || '' : '';
        unitVersion = '';
        presetUnitSelect(
            unitSelect,
            unitCurrent,
            shared ? shared.getAttribute('data-org-unit-name') || '' : '',
        );
        const loaners = loanerUnitContext(picked);
        if (unitBulkMessage) {
            unitBulkMessage.textContent =
                loaners.loaners > 0
                    ? formatMessage(hangarI18n.bulkUnitMessageLoaners, [
                          bulkShipIds.length,
                          loaners.loaners,
                      ])
                    : formatMessage(hangarI18n.bulkUnitMessage, [bulkShipIds.length]);
            unitBulkMessage.hidden = false;
        }
        if (unitLoanerHint) unitLoanerHint.hidden = !loaners.hint;
        krtModal.open(unitModal);
    }

    krtEvents.on('click', 'hangar-open-bulk-unit', openBulkUnitModal);

    krtEvents.on('click', 'hangar-bulk-origin', (btn) => {
        const shipIds = shipChecks()
            .filter((c) => selectedShips.has(c.value))
            .map((c) => c.value);
        if (shipIds.length === 0) return;
        bulkChangeOrigin({
            url: '/hangar/bulk-origin',
            shipIds,
            origin: btn.getAttribute('data-origin') || '',
            texts: {
                none: hangarI18n.bulkOriginNone,
                success: hangarI18n.bulkOriginSuccess,
                partial: hangarI18n.bulkOriginSuccessPartial,
                error: hangarI18n.bulkOriginError,
            },
            conflict: hangarConflict,
            button: /** @type {HTMLButtonElement} */ (btn),
            onDone() {
                selectedShips.clear();
                renderSelection();
                afterHangarWrite();
            },
        });
    });

    /**
     * Moves the selected ships to the chosen unit in one request, then swaps the list in place,
     * clears the selection and tells peers (REQ-HANGAR-010).
     *
     * @param {string[]} shipIds the selected ships
     * @param {string} chosen the chosen unit id, empty for none
     * @param {HTMLButtonElement | null} submitBtn the dialog's submit button
     */
    function submitBulkUnit(shipIds, chosen, submitBtn) {
        if (!unitModal) return;
        const modalEl = unitModal;
        if (submitBtn) submitBtn.disabled = true;
        krtFetch
            .write({
                method: 'POST',
                url: '/hangar/bulk-org-unit',
                payload: { shipIds, orgUnitId: chosen || null },
                toast: false,
                errorMessage: hangarI18n.bulkUnitError,
                conflict: hangarConflict,
                onSuccess(body) {
                    krtModal.close(modalEl);
                    reportBulkUnitOutcome(body, {
                        none: hangarI18n.bulkUnitNone,
                        success: hangarI18n.bulkUnitSuccess,
                        partial: hangarI18n.bulkUnitSuccessPartial,
                    });
                    selectedShips.clear();
                    renderSelection();
                    afterHangarWrite();
                },
            })
            .then(() => {
                if (submitBtn) submitBtn.disabled = false;
            });
    }

    if (unitModal) {
        unitModal.querySelectorAll('.close-unit-modal').forEach((el) => {
            el.addEventListener('click', () => {
                krtModal.close(unitModal);
            });
        });
    }

    if (unitForm && unitSelect && unitModal) {
        unitForm.addEventListener('submit', (e) => {
            e.preventDefault();
            const chosen = unitSelect.value;
            if (chosen === unitCurrent) {
                krtModal.close(unitModal);
                return;
            }
            const submitBtn = /** @type {HTMLButtonElement | null} */ (
                unitForm.querySelector('button[type="submit"]')
            );
            if (bulkShipIds) {
                submitBulkUnit(bulkShipIds, chosen, submitBtn);
                return;
            }
            if (submitBtn) submitBtn.disabled = true;
            krtFetch
                .write({
                    method: 'POST',
                    url: safeSameOriginUrl(unitForm.getAttribute('action'), unitForm.action),
                    payload: {
                        orgUnitId: chosen || null,
                        owningOrgUnitVersion: unitVersion === '' ? null : Number(unitVersion),
                    },
                    successMessage: hangarI18n.unitSuccess,
                    errorMessage: hangarI18n.unitError,
                    conflict: hangarConflict,
                    onSuccess() {
                        krtModal.close(unitModal);
                        afterHangarWrite();
                    },
                })
                .then(() => {
                    if (submitBtn) submitBtn.disabled = false;
                });
        });
    }

    /**
     * What a confirmed delete does beside refreshing the list: closing the ship dialog, or what the
     * import result dialog asked for when it opened the confirmation.
     *
     * @type {(() => void) | null}
     */
    let afterDelete = null;

    /**
     * Opens the delete confirmation for one ship.
     *
     * @param {string | null} action the ship's delete URL
     * @param {(() => void) | null} onDeleted what to do once it is deleted, null to close the ship
     *     dialog
     */
    function openDeleteConfirm(action, onDeleted) {
        if (!deleteForm) return;
        assignFormAction(deleteForm, safeSameOriginUrl(action, deleteForm.action));
        afterDelete = onDeleted;
        krtModal.open(deleteModal);
    }

    modalDeleteBtn.addEventListener('click', () => {
        openDeleteConfirm(modalDeleteBtn.getAttribute('data-action'), null);
    });

    if (deleteModal) {
        closeDeleteBtns.forEach((btn) => {
            btn.addEventListener('click', () => {
                afterDelete = null;
                krtModal.close(deleteModal);
            });
        });
    }

    if (deleteForm) {
        deleteForm.addEventListener('submit', (e) => {
            e.preventDefault();
            const submitBtn = /** @type {HTMLButtonElement | null} */ (
                deleteForm.querySelector('button[type="submit"]')
            );
            if (submitBtn) submitBtn.disabled = true;
            krtFetch
                .write({
                    method: 'POST',
                    url: safeSameOriginUrl(deleteForm.getAttribute('action'), deleteForm.action),
                    successMessage: hangarI18n.deleteSuccess,
                    errorMessage: hangarI18n.deleteError,
                    conflict: hangarConflict,
                    onSuccess() {
                        if (deleteModal) krtModal.close(deleteModal);
                        const deleted = afterDelete;
                        afterDelete = null;
                        if (deleted) {
                            deleted();
                        } else {
                            closeSavedModal();
                        }
                        afterHangarWrite();
                    },
                })
                .then(() => {
                    if (submitBtn) submitBtn.disabled = false;
                });
        });
    }

    const showModal = document.body.getAttribute('data-show-modal') === 'true';
    if (showModal) {
        openModal();
    }

    initHangarImport(afterHangarWrite, (shipId, onDeleted) => {
        openDeleteConfirm(`/hangar/${encodeURIComponent(shipId)}/delete`, onDeleted);
    });

    bindLoanerDialog({
        prefix: 'hangar',
        trigger: 'hangar-edit-loaner',
        texts: {
            success: hangarI18n.loanerSuccess,
            error: hangarI18n.loanerError,
            conflict: hangarConflict,
        },
        onSaved: afterHangarWrite,
    });

    syncVisibilityButtons = bindLoanerVisibility({
        trigger: 'hangar-loaner-visibility',
        bulkTrigger: 'hangar-bulk-visibility',
        bulkUrl: '/hangar/loaners/bulk-visibility',
        texts: {
            hideSuccess: hangarI18n.hideSuccess,
            showSuccess: hangarI18n.showSuccess,
            bulkHideSuccess: hangarI18n.bulkHideSuccess,
            bulkHidePartial: hangarI18n.bulkHidePartial,
            bulkShowSuccess: hangarI18n.bulkShowSuccess,
            bulkShowPartial: hangarI18n.bulkShowPartial,
            bulkNone: hangarI18n.bulkVisibilityNone,
            error: hangarI18n.visibilityError,
            conflict: hangarConflict,
        },
        picked: () => shipChecks().filter((c) => selectedShips.has(c.value)),
        onDone(bulk) {
            if (bulk) {
                selectedShips.clear();
                renderSelection();
            }
            afterHangarWrite();
        },
    });

    (function () {
        const deleteAllBtn = /** @type {HTMLButtonElement | null} */ (
            document.getElementById('delete-all-ships-btn')
        );
        const deleteAllModal = document.getElementById('delete-all-confirm-modal');
        const deleteAllConfirmBtn = /** @type {HTMLButtonElement} */ (
            document.getElementById('delete-all-confirm-btn')
        );
        const deleteAllCancelBtn = /** @type {HTMLButtonElement} */ (
            document.getElementById('delete-all-cancel-btn')
        );

        if (!deleteAllBtn || !deleteAllModal) return;

        deleteAllBtn.addEventListener('click', () => {
            if (deleteAllBtn.disabled) return;
            krtModal.open(deleteAllModal);
        });

        deleteAllCancelBtn.addEventListener('click', () => {
            krtModal.close(deleteAllModal);
        });

        window.addEventListener('click', (e) => {
            if (e.target === deleteAllModal) {
                krtModal.close(deleteAllModal);
            }
        });

        deleteAllConfirmBtn.addEventListener('click', () => {
            deleteAllConfirmBtn.disabled = true;
            deleteAllCancelBtn.disabled = true;

            krtFetch
                .write({
                    method: 'DELETE',
                    url: '/hangar/ships/all',
                    toast: false,
                    errorMessage: /** @type {string} */ (
                        deleteAllBtn.getAttribute('data-error-failed')
                    ),
                    conflict: hangarConflict,
                    onSuccess() {
                        krtModal.close(deleteAllModal);
                        afterHangarWrite();
                        showFrontendSuccessToast(
                            /** @type {string} */ (deleteAllBtn.getAttribute('data-success')),
                        );
                    },
                })
                .then(() => {
                    deleteAllConfirmBtn.disabled = false;
                    deleteAllCancelBtn.disabled = false;
                });
        });
    })();

    (function () {
        const homeModal = document.getElementById('home-location-modal');
        if (!homeModal) return;

        function closeHome() {
            krtModal.close(homeModal);
        }

        function refreshHomeBody() {
            const body = document.getElementById('home-location-body');
            const trigger = document.querySelector('[data-trigger="hangar-open-home"]');
            if (body && trigger && hangarI18n.homeBodyTemplate) {
                const count = trigger.getAttribute('data-ship-count') || '';
                body.textContent = hangarI18n.homeBodyTemplate.replace('{0}', count);
            }
        }

        krtEvents.on('click', 'hangar-open-home', (btn) => {
            if (btn && /** @type {HTMLButtonElement} */ (btn).disabled) return;
            refreshHomeBody();
            krtModal.open(homeModal);
        });

        homeModal.querySelectorAll('.close-home-cancel, .close-modal-home').forEach((el) => {
            el.addEventListener('click', closeHome);
        });
        window.addEventListener('click', (e) => {
            if (e.target === homeModal) {
                closeHome();
            }
        });

        const homeForm = /** @type {HTMLFormElement | null} */ (
            document.getElementById('home-location-form')
        );
        if (homeForm) {
            homeForm.addEventListener('submit', (e) => {
                e.preventDefault();
                const submitBtn = /** @type {HTMLButtonElement | null} */ (
                    homeForm.querySelector('button[type="submit"]')
                );
                const select = /** @type {HTMLSelectElement | null} */ (
                    homeForm.querySelector('select[name="locationId"]')
                );
                const locationId = select ? select.value : '';
                if (!locationId) {
                    return;
                }
                if (submitBtn) submitBtn.disabled = true;
                krtFetch
                    .write({
                        method: 'POST',
                        url: safeSameOriginUrl(homeForm.getAttribute('action'), homeForm.action),
                        payload: { locationId },
                        successMessage: hangarI18n.homeSuccess,
                        errorMessage: hangarI18n.homeError,
                        conflict: hangarConflict,
                        onSuccess() {
                            closeHome();
                            afterHangarWrite();
                        },
                    })
                    .then(() => {
                        if (submitBtn) submitBtn.disabled = false;
                    });
            });
        }
    })();

    form.addEventListener('submit', (e) => {
        e.preventDefault();
        const action = form.getAttribute('action') || form.action;
        const isUpdate = /\/update$/.test(action);
        const versionRaw = shipField('ship-version').value;
        const ownerSel = /** @type {HTMLInputElement | HTMLSelectElement | null} */ (
            form.querySelector('[name="owningOrgUnitId"]')
        );
        const payload = {
            name: shipField('ship-name').value || null,
            shipTypeId: shipField('ship-type').value || null,
            insurance: syncInsurance() || null,
            locationId: shipField('ship-location').value || null,
            fitted: shipField('ship-fitted').checked,
            version: isUpdate && versionRaw ? Number(versionRaw) : null,
            owningOrgUnitId: isUpdate ? null : ownerSel && ownerSel.value ? ownerSel.value : null,
            origin: originField.read(),
        };
        const submitBtn = /** @type {HTMLButtonElement | null} */ (
            form.querySelector('button[type="submit"]')
        );
        if (submitBtn) submitBtn.disabled = true;
        krtFetch
            .write({
                method: 'POST',
                url: safeSameOriginUrl(action, action),
                payload,
                successMessage: isUpdate ? hangarI18n.updateSuccess : hangarI18n.addSuccess,
                errorMessage: isUpdate ? hangarI18n.updateError : hangarI18n.addError,
                conflict: hangarConflict,
                onSuccess() {
                    closeSavedModal();
                    afterHangarWrite();
                },
            })
            .then(() => {
                if (submitBtn) submitBtn.disabled = false;
            });
    });

    const manufacturerSelect = /** @type {HTMLSelectElement} */ (
        document.getElementById('ship-manufacturer')
    );
    const shipTypeSelect = /** @type {HTMLSelectElement} */ (document.getElementById('ship-type'));
    chooseShipType = bindShipTypePicker(
        manufacturerSelect,
        shipTypeSelect,
        document.getElementById('ship-type-mark'),
    );
    syncConceptShip = bindConceptShipType({
        typeSelect: shipTypeSelect,
        hint: /** @type {HTMLElement | null} */ (form.querySelector('[data-concept-hint]')),
        fittedRow: document.getElementById('ship-fitted-row'),
        fitted: shipField('ship-fitted'),
        originField,
    });
    syncConceptShip();

    /** @type {number | null} */
    let hangarFilterTimer = null;

    function filterUrl() {
        const params = new URLSearchParams();
        if (filterForm) {
            const data = new FormData(filterForm);
            for (const [key, value] of data.entries()) {
                if (value !== '') {
                    params.append(key, String(value));
                }
            }
        }
        const query = params.toString();
        return `/hangar${query ? `?${query}` : ''}`;
    }

    /**
     * Swaps the list for the filter form's current state, or for `url` when given.
     *
     * @param {string | null} [url] the list URL to load instead of the form's state
     */
    function applyHangarFilter(url) {
        const target = url || filterUrl();
        if (!hangarResults) {
            window.location.assign(target);
            return;
        }
        krtFetch.swap({ url: target, container: hangarResults, history: true });
    }

    if (filterForm) {
        filterForm.addEventListener('input', (e) => {
            const target = /** @type {HTMLElement | null} */ (e.target);
            if (!target || target.id !== 'hangar-ship-filter') {
                return;
            }
            clearTimeout(hangarFilterTimer ?? undefined);
            hangarFilterTimer = setTimeout(() => {
                applyHangarFilter();
            }, 300);
        });

        filterForm.addEventListener('change', (e) => {
            const target = /** @type {HTMLInputElement | null} */ (e.target);
            if (!target || !['fitted', 'origin', 'kind', 'hidden'].includes(target.name)) {
                return;
            }
            clearTimeout(hangarFilterTimer ?? undefined);
            applyHangarFilter();
        });

        filterForm.addEventListener('submit', (e) => {
            e.preventDefault();
            clearTimeout(hangarFilterTimer ?? undefined);
            applyHangarFilter();
        });
    }

    if (hangarResults) {
        hangarResults.addEventListener('click', (e) => {
            const target = /** @type {Element} */ (e.target);
            const clear = target.closest
                ? target.closest('[data-testid="empty-state-action"]')
                : null;
            if (!clear || !hangarResults.contains(clear)) {
                return;
            }
            e.preventDefault();
            const input = /** @type {HTMLInputElement | null} */ (
                document.getElementById('hangar-ship-filter')
            );
            if (input) {
                input.value = '';
            }
            if (filterForm) {
                /** @type {NodeListOf<HTMLInputElement>} */ (
                    filterForm.querySelectorAll('input[name="fitted"], input[name="kind"]')
                ).forEach((radio) => {
                    radio.checked = radio.value === '';
                });
                /** @type {NodeListOf<HTMLInputElement>} */ (
                    filterForm.querySelectorAll('input[name="origin"], input[name="hidden"]')
                ).forEach((box) => {
                    box.checked = false;
                });
            }
            clearTimeout(hangarFilterTimer ?? undefined);
            applyHangarFilter(clear.getAttribute('href'));
        });
    }

    krtFetch.bindSwap({ container: '#hangar-results', history: true });
});

document.addEventListener('DOMContentLoaded', () => {
    if (!document.querySelector('#hangar-results')) return;
    krtPageSections.create({
        topicClass: 'CATALOGUE',
        topic: 'catalogue',
        sections: { catalogue: { container: '#hangar-results' } },
        pageUrl() {
            return window.location.pathname + window.location.search;
        },
        receiver: { coalesceMs: 1500 },
    });
});
