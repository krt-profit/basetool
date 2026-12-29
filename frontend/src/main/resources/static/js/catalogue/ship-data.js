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

/** The manufacturer table's container, which a `catalogue` change re-renders too. */
const MANUFACTURERS = '#manufacturers-results';

/** The id of the manufacturer table, which its search filters on the client. */
const MANUFACTURER_TABLE = 'manufacturersTable';

/** The id of the manufacturer table's search field. */
const MANUFACTURER_SEARCH = 'filterManufacturers';

/**
 * Tells whether the focus is inside the manufacturer table, so a `catalogue` change waits behind
 * the live-sync pill as it does while the ship-type list holds the focus.
 *
 * @returns {boolean} true while an element inside the table has the focus
 */
function manufacturersHoldFocus() {
    const container = document.querySelector(MANUFACTURERS);
    const active = document.activeElement;
    return !!container && !!active && container.contains(active);
}

/**
 * Re-renders the manufacturer table in place; it lists every manufacturer, so the swap carries
 * neither the ship-type search nor its page.
 *
 * @param {KrtSectionGuard} [canApply] the peer refresh guard for both catalogue tables
 */
function refreshManufacturers(canApply) {
    krtFetch.swap(
        {
            url: window.location.pathname,
            container: MANUFACTURERS,
            fragmentValue: 'manufacturers',
            history: false,
            preserveScroll: true,
        },
        canApply && (() => canApply('catalogue')),
    );
}

/**
 * The ship-type list's seam in the global catalogue room (REQ-FE-010): a concept-ship override,
 * a ship type's or a manufacturer's visibility change, an APPLY or a sync announces `catalogue`,
 * which re-renders the list on its current page and the manufacturer table. A catalogue trigger
 * that can have changed the column „Loaner" announces `loaners`, which re-renders the list with
 * it: a loaner revision applied or rolled back, a mapping, a pair override and a ship-type merge
 * always, a concept-ship override and a P4K write when a grant or a ship type's name, P4K GUID or
 * retirement changed (REQ-ADMIN-001, REQ-HANGAR-040).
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
    receiver: {
        coalesceMs: 1500,
        busyTest: (sectionKey) => sectionKey === 'catalogue' && manufacturersHoldFocus(),
        refresh(sectionKeys, run, canApply) {
            run(sectionKeys);
            if (sectionKeys.includes('catalogue')) {
                refreshManufacturers(canApply);
            }
        },
    },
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

/**
 * Opens the concept rows an administrator had opened again in a swapped ship-type list.
 *
 * @param {Element} container the ship-type list's container
 */
function reopenConceptRows(container) {
    container.querySelectorAll('[data-trigger="shipdata-concept-toggle"]').forEach((toggle) => {
        const rowId = toggle.getAttribute('aria-controls') || '';
        if (openConceptRows.has(rowId)) {
            setConceptRowOpen(/** @type {HTMLElement} */ (toggle), true);
        }
    });
}

document.addEventListener('krt:swapped', (event) => {
    const detail = /** @type {CustomEvent<{ container?: Element }>} */ (event).detail;
    const swapped = detail ? detail.container : null;
    if (!swapped) {
        return;
    }
    if (swapped === document.querySelector(RESULTS)) {
        reopenConceptRows(swapped);
    } else if (swapped === document.querySelector(MANUFACTURERS)) {
        const search = /** @type {HTMLInputElement | null} */ (
            document.getElementById(MANUFACTURER_SEARCH)
        );
        filterTable(MANUFACTURER_TABLE, search ? search.value : '');
    }
});

/**
 * Sets a ship type's concept-ship override from a press on a segment of its control
 * (REQ-P4K-081): the arrow keys move nothing, so no override on the way is written. The list is
 * re-rendered after a success and carries the override's new counter; a failure leaves the control
 * on the override the page showed, and a stale counter opens the conflict confirm.
 *
 * @param {HTMLElement} segment the segment the administrator pressed
 */
function changeConceptOverride(segment) {
    const setting = /** @type {HTMLElement | null} */ (segment.closest('.sd-concept__setting'));
    if (!setting || segment.getAttribute('aria-pressed') === 'true') {
        return;
    }
    const i18n = shipDataI18n;
    const state = segment.dataset.value || '';
    const name = setting.dataset.shipTypeName || '';
    sections
        .write({
            method: 'POST',
            url: `/ship-data/ship-types/${encodeURIComponent(setting.dataset.shipTypeId || '')}/concept-override`,
            payload: { state, version: Number(setting.dataset.version || '0') },
            submitter: segment,
            toast: false,
            errorMessage: i18n.conceptError,
            conflict: shipDataConflict,
        })
        .then((result) => {
            if (!result.ok) {
                return;
            }
            showFrontendSuccessToast(
                (i18n[`conceptSaved.${state}`] || i18n.saved).replace('{0}', () => name),
            );
            sections.refresh('catalogue', { broadcast: false });
        });
}

krtEvents.on('click', 'shipdata-concept-setting', changeConceptOverride);

/**
 * Hides or shows a ship type or a manufacturer from its toggle (REQ-ADMIN-001). The write goes
 * through the section seam; after a success the manufacturer table or, for a ship type, the list on
 * its page is re-rendered, so the page shows the new state without waiting for the `catalogue`
 * frame the backend announces to the peers. A failure leaves the toggle as the page showed it.
 *
 * @param {HTMLFormElement} form the toggle's form, whose hidden input carries the flag to set
 */
function toggleVisibility(form) {
    const hiddenInput = /** @type {HTMLInputElement | null} */ (
        form.querySelector('input[name="hidden"]')
    );
    const desired = hiddenInput ? hiddenInput.value === 'true' : true;
    const table = document.querySelector(MANUFACTURERS);
    const inTable = !!table && table.contains(form);
    sections
        .write({
            method: 'POST',
            url: `${form.getAttribute('action')}?hidden=${desired}`,
            submitter: form.querySelector('button[type="submit"]'),
            toast: false,
            errorMessage: shipDataI18n.toggleError,
            conflict: shipDataConflict,
        })
        .then((result) => {
            if (!result.ok) {
                return;
            }
            showFrontendSuccessToast(shipDataI18n.saved);
            if (inTable) {
                refreshManufacturers();
            } else {
                sections.refresh('catalogue', { broadcast: false });
            }
        });
}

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
        document.getElementById(MANUFACTURER_SEARCH)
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
        toggleVisibility(form);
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
