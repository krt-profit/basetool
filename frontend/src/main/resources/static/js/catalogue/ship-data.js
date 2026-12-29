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

/** The ship-type list's container, swapped in place by paging, search and refresh. */
const RESULTS = '#ship-types-results';

/** The manufacturer table's container, which a `catalogue` change re-renders too. */
const MANUFACTURERS = '#manufacturers-results';

/** The id of the manufacturer table, which its search filters on the client. */
const MANUFACTURER_TABLE = 'manufacturersTable';

/** The id of the manufacturer table's search field. */
const MANUFACTURER_SEARCH = 'filterManufacturers';

const CATALOGUE_ROOM = { topicClass: 'CATALOGUE', topic: 'catalogue' };
const COALESCE_MS = 1500;

/**
 * Holds a catalogue change while the other table has focus.
 *
 * @param {string} selector the other table's container
 * @returns {boolean} whether the focus holds back both tables
 */
function holdsFocus(selector) {
    return !!document.activeElement?.closest(selector);
}

/** The paginated ship-type list receives both catalogue and loaner changes. */
const shipTypes = krtPageSections.create({
    ...CATALOGUE_ROOM,
    sections: {
        catalogue: { container: RESULTS, fragmentValue: 'results' },
        loaners: { container: RESULTS, fragmentValue: 'results' },
    },
    pageUrl() {
        return window.location.pathname + window.location.search;
    },
    receiver: {
        coalesceMs: COALESCE_MS,
        busyTest: (sectionKey) => sectionKey === 'catalogue' && holdsFocus(MANUFACTURERS),
    },
});

/** The full manufacturer table tracks catalogue changes independently of ship-type swaps. */
const manufacturers = krtPageSections.create({
    ...CATALOGUE_ROOM,
    sections: {
        catalogue: { container: MANUFACTURERS, fragmentValue: 'manufacturers' },
    },
    pageUrl: () => window.location.pathname,
    receiver: {
        coalesceMs: COALESCE_MS,
        busyTest: () => holdsFocus(RESULTS),
    },
});

/**
 * A local swap can remove the focused control that kept either table waiting.
 *
 * @param {KrtPageSections} table the table whose fragment covers all its keys
 * @param {KrtSectionRefreshOpts} options the local navigation or row refresh
 * @returns {Promise<boolean>} whether the table was shown
 */
async function refreshTable(table, options) {
    const [shown] = await table.refresh(Object.keys(table.sections), options);
    if (shown) {
        shipTypes.receiver?.flushReadyDeferred();
        manufacturers.receiver?.flushReadyDeferred();
    }
    return shown;
}

const afterShipNavigation = bindCatalogueList({
    formSelector: '#ship-types-filter',
    containerSelector: RESULTS,
    listUrl: '/ship-data',
    navigate: (url) => refreshTable(shipTypes, { navigateTo: url }),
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
        receiver: { coalesceMs: COALESCE_MS },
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
 * Saves a catalogue row and refreshes the table that owns it.
 *
 * @param {KrtPageSections} table the table containing the submitted control
 * @param {KrtWriteOpts} options the row's request
 * @param {string} confirmation the localized success message
 */
async function saveCatalogueRow(table, options, confirmation) {
    const result = await table.write({
        ...options,
        method: 'POST',
        toast: false,
        conflict: shipDataConflict,
    });
    if (!result.ok) return;
    showFrontendSuccessToast(confirmation);
    if (table === shipTypes) await afterShipNavigation?.();
    await refreshTable(table, { broadcast: false });
}

/**
 * Sets the concept-ship override when the administrator presses a different segment (REQ-P4K-081).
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
    void saveCatalogueRow(
        shipTypes,
        {
            url: `/ship-data/ship-types/${encodeURIComponent(setting.dataset.shipTypeId || '')}/concept-override`,
            payload: { state, version: Number(setting.dataset.version || '0') },
            submitter: segment,
            errorMessage: i18n.conceptError,
        },
        (i18n[`conceptSaved.${state}`] || i18n.saved).replace('{0}', () => name),
    );
}

krtEvents.on('click', 'shipdata-concept-setting', changeConceptOverride);

/**
 * Hides or shows a ship type or a manufacturer from its toggle (REQ-ADMIN-001).
 *
 * @param {HTMLFormElement} form the toggle's form, whose hidden input carries the flag to set
 */
function toggleVisibility(form) {
    const hiddenInput = /** @type {HTMLInputElement | null} */ (
        form.querySelector('input[name="hidden"]')
    );
    const desired = hiddenInput ? hiddenInput.value === 'true' : true;
    const table = form.closest(MANUFACTURERS) ? manufacturers : shipTypes;
    void saveCatalogueRow(
        table,
        {
            url: `${form.getAttribute('action')}?hidden=${desired}`,
            submitter: form.querySelector('button[type="submit"]'),
            errorMessage: shipDataI18n.toggleError,
        },
        shipDataI18n.saved,
    );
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
