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

/* global LOANER_MATRIX_MSG, LOANER_MATRIX_CONFLICT */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { krtSearchableSelect } from '/js/kernel/krt-searchable-select.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { formatLoanerMessage } from '/js/catalogue/loaner-matrix-format.js';

/** The pair overrides' write route. */
const PAIRS_URL = '/admin/loaner-matrix/pairs';

/** The picker's search, which offers only flight-ready game types. */
const SEARCH_URL = '/admin/loaner-matrix/ship-types?kind=LOANER&q=';

/** A pair write changes what every tab reads: the pairs, the dry run and the tab counts. */
const REFRESH = ['loaner-revisions', 'loaner-texts', 'loaner-pairs'];

/** The query parameter that names the granting type shown, so a link can open the tab on it. */
const TYPE_PARAM = 'type';

/** The keys that move the selection through the list of granting types. */
const LIST_KEYS = ['ArrowDown', 'ArrowUp', 'Home', 'End'];

/**
 * The granting type whose pairs show, kept across every re-render of the tab; a link names it in
 * {@link TYPE_PARAM}.
 *
 * @type {{ id: string }}
 */
const selection = { id: '' };

/**
 * Lists the rows of the granting types below a root.
 *
 * @param {ParentNode} root the container to scan
 * @returns {HTMLElement[]} the rows in list order
 */
function typeRows(root) {
    return Array.from(root.querySelectorAll('[data-trigger="loaner-pairs-select"]')).map(
        (node) => /** @type {HTMLElement} */ (node),
    );
}

/**
 * Shows the selected granting type's pairs and makes its row the list's one tab stop, or the first
 * type when the selected one is gone.
 *
 * @param {ParentNode} root the re-rendered part of the page
 */
function showSelected(root) {
    const rows = typeRows(root);
    if (rows.length === 0) {
        return;
    }
    const chosen = rows.find((row) => row.dataset.grantingId === selection.id) || rows[0];
    const id = chosen.dataset.grantingId || '';
    rows.forEach((row) => {
        const active = row === chosen;
        row.classList.toggle('is-active', active);
        row.setAttribute('aria-selected', String(active));
        row.tabIndex = active ? 0 : -1;
    });
    root.querySelectorAll('[data-loaner-pairs-detail]').forEach((node) => {
        const detail = /** @type {HTMLElement} */ (node);
        detail.hidden = detail.dataset.grantingId !== id;
    });
    selection.id = id;
}

/**
 * Turns the pickers of flight-ready types below a root into comboboxes; a picker already turned is
 * skipped.
 *
 * @param {ParentNode} root the container to scan
 */
function enhancePickers(root) {
    root.querySelectorAll('select[data-loaner-grant-pick]').forEach((node) => {
        const select = /** @type {HTMLSelectElement} */ (node);
        krtSearchableSelect(select, {
            remoteSource: (query) =>
                krtFetch
                    .getJson(SEARCH_URL + encodeURIComponent(query))
                    .then((list) => {
                        const options = /** @type {ApiDto<'LoanerShipTypeOptionDto'>[] | null} */ (
                            list
                        );
                        return (options || []).map((option) => ({
                            value: option.id || '',
                            label: option.name || '',
                        }));
                    })
                    .catch(() => []),
            explicitChoice: true,
        });
    });
}

/**
 * Selects a granting type for the administrator: shows its pairs, names it in the address bar so
 * the tab can be linked to it, and moves the focus onto its row when the keyboard chose it.
 *
 * @param {HTMLElement} row the granting type's row
 * @param {boolean} focus whether the row takes the focus
 */
function selectType(row, focus) {
    selection.id = row.dataset.grantingId || '';
    const panel = row.closest('[data-loaner-pairs-panel]');
    if (!panel) {
        return;
    }
    showSelected(panel);
    enhancePickers(panel);
    const url = new URL(window.location.href);
    url.searchParams.set(TYPE_PARAM, selection.id);
    window.history.replaceState(window.history.state, '', url.pathname + url.search);
    if (focus) {
        row.focus();
    }
}

/**
 * Moves the selection through the list of granting types with ↑/↓, Home and End.
 *
 * @param {KeyboardEvent} event the keydown event
 */
function onTypeListKey(event) {
    const target = event.target;
    if (!(target instanceof HTMLElement) || LIST_KEYS.indexOf(event.key) < 0) {
        return;
    }
    const list = target.closest('[data-loaner-pairs-types]');
    if (!list) {
        return;
    }
    event.preventDefault();
    const rows = typeRows(list);
    const current = rows.findIndex((row) => row.getAttribute('aria-selected') === 'true');
    const last = rows.length - 1;
    /** @type {Record<string, number>} */
    const next = {
        ArrowDown: Math.min(last, current + 1),
        ArrowUp: Math.max(0, current - 1),
        Home: 0,
        End: last,
    };
    selectType(rows[next[event.key]], true);
}

/**
 * Names a write's effect in its toast.
 *
 * @param {string} label the pair, as „Kraken → Polaris"
 * @param {ApiDto<'LoanerPairWriteResultDto'> | null} result the write's answer
 * @returns {string} the toast
 */
function savedMessage(label, result) {
    const setting = result && result.setting ? result.setting : 'AUTOMATIC';
    const effect = result && result.effect ? result.effect : null;
    return formatLoanerMessage(
        LOANER_MATRIX_MSG.pairSaved,
        label,
        LOANER_MATRIX_MSG[`pairSetting${setting}`] || setting,
        effect ? effect.members || 0 : 0,
        effect ? effect.loanersAdded || 0 : 0,
        effect ? effect.loanersRemoved || 0 : 0,
        effect ? effect.detachedUnits || 0 : 0,
    );
}

/**
 * Wires the tab „Paare" of the page „Loaner-Matrix" (REQ-HANGAR-038, REQ-HANGAR-040): the list of
 * granting types selects whose pairs show, a press on a segment of a pair's setting writes that
 * setting (the arrow keys move nothing, so no setting passed on the way is written), and the
 * picker of flight-ready types grants a loaner of the administrator's own. Every write names its
 * effect in a toast, re-renders the tabs in place and tells the other open pages; a refused or
 * stale write re-renders the tab so the setting shows what holds.
 *
 * @param {KrtPageSections} sections the page's section seam
 */
export function initLoanerPairs(sections) {
    /**
     * Sends one pair's setting.
     *
     * @param {HTMLElement} submitter the control that started it
     * @param {{ shipTypeId: string, loanerTypeId: string, setting: string, version: number | null }} payload
     *     the pair, its setting and the counter the page showed
     * @param {string} label the pair, as „Kraken → Polaris"
     */
    function send(submitter, payload, label) {
        sections.write({
            method: 'POST',
            url: PAIRS_URL,
            payload,
            submitter,
            toast: false,
            errorMessage: LOANER_MATRIX_MSG.pairError,
            conflict: LOANER_MATRIX_CONFLICT,
            refresh: REFRESH,
            onSuccess(body) {
                showFrontendSuccessToast(
                    savedMessage(
                        label,
                        /** @type {ApiDto<'LoanerPairWriteResultDto'> | null} */ (body),
                    ),
                );
            },
            onError() {
                sections.refresh(['loaner-pairs']);
                return false;
            },
        });
    }

    selection.id = new URLSearchParams(window.location.search).get(TYPE_PARAM) || '';

    krtEvents.on('click', 'loaner-pairs-select', (row) => {
        selectType(row, false);
    });

    document.addEventListener('keydown', onTypeListKey);

    krtEvents.on('click', 'loaner-pair-setting', (segment) => {
        if (segment.getAttribute('aria-pressed') === 'true') {
            return;
        }
        const row = /** @type {HTMLElement | null} */ (segment.closest('[data-loaner-pair]'));
        if (!row) {
            return;
        }
        const setting = segment.dataset.value || '';
        if (setting === 'GRANT' && row.dataset.source === 'ARTICLE') {
            showFrontendErrorToast(LOANER_MATRIX_MSG.pairCovered);
            return;
        }
        const version = row.dataset.version;
        send(
            segment,
            {
                shipTypeId: row.dataset.shipTypeId || '',
                loanerTypeId: row.dataset.loanerTypeId || '',
                setting,
                version: version === undefined || version === '' ? null : Number(version),
            },
            row.dataset.pairLabel || '',
        );
    });

    krtEvents.on('click', 'loaner-pair-grant', (button) => {
        const grant = /** @type {HTMLElement | null} */ (
            button.closest('[data-loaner-pair-grant]')
        );
        const hidden =
            /** @type {(HTMLElement & { krtCombobox?: KrtComboboxController }) | null} */ (
                grant ? grant.querySelector('select[data-loaner-grant-pick]') : null
            );
        const chosen = hidden && hidden.krtCombobox ? hidden.krtCombobox.selection() : null;
        if (!grant || !chosen || !chosen.value) {
            showFrontendErrorToast(LOANER_MATRIX_MSG.pairPickFirst);
            return;
        }
        send(
            button,
            {
                shipTypeId: grant.dataset.shipTypeId || '',
                loanerTypeId: chosen.value,
                setting: 'GRANT',
                version: null,
            },
            formatLoanerMessage(
                LOANER_MATRIX_MSG.pairLabel,
                grant.dataset.shipTypeName || '',
                chosen.label,
            ),
        );
    });

    document.addEventListener('krt:swapped', (event) => {
        const detail = /** @type {CustomEvent<{ container?: Element }>} */ (event).detail;
        const root = detail && detail.container ? detail.container : document;
        showSelected(root);
        enhancePickers(root);
    });

    showSelected(document);
    enhancePickers(document);
}
