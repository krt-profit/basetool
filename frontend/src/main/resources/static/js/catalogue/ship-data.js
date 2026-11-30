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

/* global shipDataI18n, shipDataConflict, shipDataResetUrl */

import { krtAutocomplete } from '/js/kernel/autocomplete.js';
import { showFrontendSuccessToast } from '/js/kernel/toast.js';
import { resetUnsavedChanges } from '/js/kernel/unsaved-changes.js';
import { krtModal } from '/js/kernel/krt-modal.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtHooks } from '/js/kernel/krt-hooks.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { bindCatalogueList } from '/js/catalogue/catalogue-list.js';

bindCatalogueList({
    formSelector: '#ship-types-filter',
    containerSelector: '#ship-types-results',
    listUrl: '/ship-data',
});

/** The ship-type list's container, swapped in place by paging, search and refresh. */
const RESULTS = '#ship-types-results';

/**
 * The ship-type list's seam in the global catalogue room (REQ-FE-010): a concept-ship override,
 * an APPLY or a sync announces `catalogue`, every change of what grants what `loaners`
 * (REQ-ADMIN-001); both re-render the list with its column „Loaner" on its current page.
 */
const sections = krtPageSections.create({
    topicClass: 'CATALOGUE',
    topic: 'catalogue',
    sections: {
        catalogue: { container: RESULTS, fragmentValue: 'results' },
        loaners: { container: RESULTS, fragmentValue: 'results' },
    },
    pageUrl() {
        return window.location.pathname + window.location.search;
    },
    receiver: { coalesceMs: 1500 },
});

/** The administrators' banner „Loaner-Matrix wartet", absent for a member. */
const LOANER_BANNER = '#ship-data-loaner-banner';

if (document.querySelector(LOANER_BANNER)) {
    /*
     * The banner's seam in the admin catalogue room (REQ-HANGAR-033): every loaner matrix read,
     * mapping and apply announces `loaner-revisions`, which re-renders the banner in place.
     */
    krtPageSections.create({
        topicClass: 'CATALOGUE_ADMIN',
        topic: 'catalogue-admin',
        sections: {
            'loaner-revisions': { container: LOANER_BANNER, fragmentValue: 'loaner-banner' },
        },
        pageUrl() {
            return window.location.pathname;
        },
        receiver: { coalesceMs: 1500 },
    });
}

/**
 * The ids of the concept-ship rows an administrator opened, kept across every swap of the list.
 *
 * @type {Set<string>}
 */
const openConceptRows = new Set();

/**
 * Opens or closes the concept-ship row a chevron controls.
 *
 * @param {HTMLElement} toggle the chevron
 * @param {boolean} open whether the row is shown
 */
function setConceptRowOpen(toggle, open) {
    const rowId = toggle.getAttribute('aria-controls') || '';
    const row = document.getElementById(rowId);
    if (!row) {
        return;
    }
    row.hidden = !open;
    toggle.setAttribute('aria-expanded', String(open));
    if (open) {
        openConceptRows.add(rowId);
    } else {
        openConceptRows.delete(rowId);
    }
}

krtEvents.on('click', 'shipdata-concept-toggle', (el) => {
    setConceptRowOpen(el, el.getAttribute('aria-expanded') !== 'true');
});

document.addEventListener('krt:swapped', (event) => {
    const detail = /** @type {CustomEvent<{ container?: Element }>} */ (event).detail;
    const container = document.querySelector(RESULTS);
    if (!detail || !container || detail.container !== container) {
        return;
    }
    container.querySelectorAll('[data-trigger="shipdata-concept-toggle"]').forEach((toggle) => {
        const rowId = toggle.getAttribute('aria-controls') || '';
        if (openConceptRows.has(rowId)) {
            setConceptRowOpen(/** @type {HTMLElement} */ (toggle), true);
        }
    });
});

/**
 * Sets a ship type's concept-ship override from its segmented control (REQ-P4K-081). The list is
 * re-rendered after a success; a failure puts the control back on the override the page showed,
 * and a stale counter opens the conflict confirm.
 *
 * @param {HTMLInputElement} input the radio the administrator picked
 */
function changeConceptOverride(input) {
    const setting = /** @type {HTMLElement | null} */ (input.closest('.sd-concept__setting'));
    if (!setting) {
        return;
    }
    const i18n = shipDataI18n;
    const state = input.value;
    const shown = setting.dataset.state || '';
    const name = setting.dataset.shipTypeName || '';
    const restore = () => {
        setting.querySelectorAll('input[type="radio"]').forEach((radio) => {
            const r = /** @type {HTMLInputElement} */ (radio);
            r.checked = r.value === shown;
        });
    };
    sections
        .write({
            method: 'POST',
            url: `/ship-data/ship-types/${encodeURIComponent(setting.dataset.shipTypeId || '')}/concept-override`,
            payload: { state, version: Number(setting.dataset.version || '0') },
            submitter: input,
            toast: false,
            errorMessage: i18n.conceptError,
            conflict: shipDataConflict,
        })
        .then((result) => {
            if (!result.ok) {
                restore();
                return;
            }
            const saved = /** @type {ApiDto<'ShipTypeDto'>} */ (result.body);
            if (saved && saved.conceptOverride) {
                setting.dataset.state = saved.conceptOverride.state;
                setting.dataset.version = String(saved.conceptOverride.version);
            }
            showFrontendSuccessToast(
                (i18n[`conceptSaved.${state}`] || i18n.saved).replace('{0}', () => name),
            );
            sections.refresh('catalogue', { broadcast: false });
        });
}

document.addEventListener('change', (event) => {
    const input = event.target;
    if (
        input instanceof HTMLInputElement &&
        input.type === 'radio' &&
        input.closest('.sd-concept__setting')
    ) {
        changeConceptOverride(input);
    }
});

document.addEventListener('DOMContentLoaded', () => {
    const shipTypesData = /** @type {HTMLDataListElement | null} */ (
        document.getElementById('shipTypeNames-data')
    );
    const shipTypeNames = shipTypesData
        ? Array.from(shipTypesData.options).map((o) => {
              return o.value;
          })
        : [];
    const mfgData = /** @type {HTMLDataListElement | null} */ (
        document.getElementById('mfgNames-data')
    );
    const mfgNames = mfgData
        ? Array.from(mfgData.options).map((o) => {
              return o.value;
          })
        : [];

    const inpShipTypes = /** @type {HTMLInputElement | null} */ (
        document.getElementById('filterShipTypes')
    );
    if (inpShipTypes) krtAutocomplete(inpShipTypes, shipTypeNames);

    const inpMfgs = /** @type {HTMLInputElement | null} */ (
        document.getElementById('filterManufacturers')
    );
    if (inpMfgs) krtAutocomplete(inpMfgs, mfgNames);
});

/**
 * Hides every table row whose first cell does not contain the query, case-insensitively.
 *
 * @param {string} tableId id of the table to filter
 * @param {string} query the text to look for
 */
function filterTable(tableId, query) {
    const filter = query.toUpperCase();
    const table = document.getElementById(tableId);
    if (!table) {
        return;
    }
    const tr = table.getElementsByTagName('tr');
    for (let i = 1; i < tr.length; i++) {
        const td = tr[i].getElementsByTagName('td')[0];
        if (td) {
            const txtValue = td.textContent || td.innerText;
            if (txtValue.toUpperCase().indexOf(filter) > -1) {
                tr[i].style.display = '';
            } else {
                tr[i].style.display = 'none';
            }
        }
    }
}

/**
 * Closes a modal overlay after discarding the unsaved-changes guard.
 *
 * @param {string | null} id the overlay id
 */
function closeModal(id) {
    resetUnsavedChanges();
    krtModal.close(id);
}

krtHooks.filterTable = filterTable;

document.addEventListener('DOMContentLoaded', () => {
    document.querySelectorAll('.krt-modal-overlay').forEach((m) => {
        m.addEventListener('click', (e) => {
            if (e.target === m) {
                krtModal.close(m);
            }
        });
    });
});

krtEvents.on('click', 'ship-close-modal', (el) => {
    closeModal(el.getAttribute('data-modal-id'));
});

function initShipData() {
    const i18n = shipDataI18n;
    const conflict = shipDataConflict;

    document.addEventListener('submit', (e) => {
        const form = /** @type {HTMLFormElement} */ (e.target);
        if (!form.classList || !form.classList.contains('js-visibility-toggle')) {
            return;
        }
        e.preventDefault();
        const hiddenInput = /** @type {HTMLInputElement | null} */ (
            form.querySelector('input[name="hidden"]')
        );
        const desired = hiddenInput ? hiddenInput.value === 'true' : true;
        const btn = /** @type {HTMLButtonElement | null} */ (
            form.querySelector('button[type="submit"]')
        );
        if (btn) {
            btn.disabled = true;
        }
        krtFetch
            .write({
                method: 'POST',
                url: `${form.getAttribute('action')}?hidden=${desired}`,
                toast: false,
                errorMessage: i18n.toggleError,
                conflict,
                onSuccess() {
                    const row = form.closest('tr');
                    if (row) {
                        row.classList.toggle('sd-row--hidden', desired);
                    }
                    if (hiddenInput) {
                        hiddenInput.value = (!desired).toString();
                    }
                    if (btn) {
                        btn.textContent = desired
                            ? form.getAttribute('data-label-show')
                            : form.getAttribute('data-label-hide');
                    }
                    showFrontendSuccessToast(i18n.saved);
                },
            })
            .then(() => {
                if (btn) {
                    btn.disabled = false;
                }
            });
    });

    krtEvents.on('click', 'shipdata-reset', (target) => {
        const el = /** @type {HTMLButtonElement} */ (target);
        el.disabled = true;
        krtFetch
            .write({
                method: 'POST',
                url: shipDataResetUrl,
                toast: false,
                errorMessage: i18n.resetError,
                conflict,
                onSuccess() {
                    closeModal('reset-fitted-confirm-modal');
                    showFrontendSuccessToast(i18n.resetSuccess);
                },
            })
            .then(() => {
                el.disabled = false;
            });
    });
}

initShipData();
