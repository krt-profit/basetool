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

/** The dialog that reports a wrong value of the loadout on view (REQ-LCALC-009). */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { openOwnDialog } from '/js/kernel/own-dialog.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';

const VALUE_REPORT_MODAL = 'loadout-value-report-modal';

/**
 * Wires the dialog. A report carries the slots on view, saved or not, and never a note.
 *
 * @param {{ sections: KrtPageSections, text: (name: string) => string,
 *     draft: import('/js/loadout/ship-loadout-draft.js').LoadoutDraft }} page the page and its
 *     unsaved state
 */
export function initValueReport({ sections, text, draft }) {
    const dialog = document.getElementById('loadout-value-report-form');
    const choice = document.getElementById('loadout-value-report-value');
    if (!(dialog instanceof HTMLFormElement) || !(choice instanceof HTMLSelectElement)) return;
    const form = dialog;
    const values = choice;
    /**
     * What the present opening of the dialog reports about.
     *
     * @type {{ dialog: import('/js/kernel/own-dialog.js').OwnDialog, url: string,
     *     entries: object[], assignments: object[] } | null}
     */
    let opened = null;

    krtEvents.on('click', 'loadout-value-report-open', () => {
        const offered = document.getElementById('loadout-reportable-values');
        if (!(offered instanceof HTMLTemplateElement)) return;
        form.reset();
        values.replaceChildren(offered.content.cloneNode(true));
        opened = {
            dialog: openOwnDialog(VALUE_REPORT_MODAL, { focus: values }),
            url: `${draft.loadoutUrl()}/value-reports`,
            entries: draft.entries(),
            assignments: draft.assignments(),
        };
    });

    /**
     * Reads a field of the dialog.
     *
     * @param {string} name the field's name
     * @returns {string} what it holds
     */
    function typed(name) {
        const field = /** @type {HTMLInputElement | null} */ (form.elements.namedItem(name));
        return field?.value.trim() || '';
    }

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!opened) return;
        const { dialog, url, entries, assignments } = opened;
        const payload = {
            value: values.value,
            shown: Number(typed('shown')),
            text: typed('text') || null,
            entries,
            assignments,
        };
        await draft.writes.send(dialog, 'other', async () => {
            const { ok } = await sections.write({
                method: 'POST',
                url,
                payload,
                submitter: event.submitter,
                successMessage: text('valueReported'),
                onConflict: refused,
                onError: (/** @type {number} */ _status, /** @type {any} */ body) => refused(body),
            });
            if (ok) dialog.close();
            return ok;
        });
    });
}

/**
 * Shows why the report was refused.
 *
 * @param {any} body the problem body
 * @returns {boolean} whether the body says why
 */
function refused(body) {
    if (!body?.detail) return false;
    showFrontendErrorToast(body.detail);
    return true;
}
