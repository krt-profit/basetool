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

/** The pair overrides' write route. */
const PAIRS_URL = '/admin/loaner-matrix/pairs';

/** The picker's search, which offers only flight-ready game types. */
const SEARCH_URL = '/admin/loaner-matrix/ship-types?kind=LOANER&q=';

/** A pair write changes what every tab reads: the pairs, the dry run and the tab counts. */
const REFRESH = ['loaner-revisions', 'loaner-texts', 'loaner-pairs'];

/**
 * The granting type whose pairs show, kept across every re-render of the tab.
 *
 * @type {{ id: string }}
 */
const selection = { id: '' };

/**
 * Fills the placeholders of a message.
 *
 * @param {string} template the message with {0}, {1}, … placeholders
 * @param {...(string | number)} values the values in placeholder order
 * @returns {string} the filled message
 */
function format(template, ...values) {
    return values.reduce(
        (/** @type {string} */ text, value, index) =>
            text.replace(`{${index}}`, () => String(value)),
        template,
    );
}

/**
 * Shows the selected granting type's pairs and marks its row, or the first type when the selected
 * one is gone.
 *
 * @param {ParentNode} root the re-rendered part of the page
 */
function showSelected(root) {
    const rows = Array.from(root.querySelectorAll('[data-trigger="loaner-pairs-select"]')).map(
        (node) => /** @type {HTMLElement} */ (node),
    );
    if (rows.length === 0) {
        return;
    }
    const present = rows.some((row) => row.dataset.grantingId === selection.id);
    const id = present ? selection.id : rows[0].dataset.grantingId || '';
    rows.forEach((row) => {
        const active = row.dataset.grantingId === id;
        row.classList.toggle('is-active', active);
        row.setAttribute('aria-selected', String(active));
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
 * Names a write's effect in its toast.
 *
 * @param {string} label the pair, as „Kraken → Polaris"
 * @param {ApiDto<'LoanerPairWriteResultDto'> | null} result the write's answer
 * @returns {string} the toast
 */
function savedMessage(label, result) {
    const setting = result && result.setting ? result.setting : 'AUTOMATIC';
    const effect = result && result.effect ? result.effect : null;
    return format(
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
 * granting types selects whose pairs show, a pair's setting writes at once, and the picker of
 * flight-ready types grants a loaner of the administrator's own. Every write names its effect in a
 * toast, re-renders the tabs in place and tells the other open pages; a refused or stale write
 * re-renders the tab so the setting shows what holds.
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

    krtEvents.on('click', 'loaner-pairs-select', (row) => {
        selection.id = row.dataset.grantingId || '';
        const panel = row.closest('[data-loaner-pairs-panel]');
        if (panel) {
            showSelected(panel);
            enhancePickers(panel);
        }
    });

    document.addEventListener('change', (event) => {
        const input = event.target;
        if (!(input instanceof HTMLInputElement) || input.type !== 'radio') {
            return;
        }
        const row = /** @type {HTMLElement | null} */ (input.closest('[data-loaner-pair]'));
        if (!row || !input.name.startsWith('loaner-pair-')) {
            return;
        }
        const label = row.dataset.pairLabel || '';
        if (input.value === 'GRANT' && row.dataset.source === 'ARTICLE') {
            showFrontendErrorToast(LOANER_MATRIX_MSG.pairCovered);
            sections.refresh(['loaner-pairs']);
            return;
        }
        const version = row.dataset.version;
        send(
            input,
            {
                shipTypeId: row.dataset.shipTypeId || '',
                loanerTypeId: row.dataset.loanerTypeId || '',
                setting: input.value,
                version: version === undefined || version === '' ? null : Number(version),
            },
            label,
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
            format(LOANER_MATRIX_MSG.pairLabel, grant.dataset.shipTypeName || '', chosen.label),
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
