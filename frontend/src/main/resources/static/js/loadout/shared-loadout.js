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

/**
 * The page behind a share code (REQ-LOADOUT-037): it follows the owner's changes in place, compares
 * the loadout with the chosen basis, takes it over onto an own ship and reports it.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtPageSections } from '/js/kernel/krt-page-sections.js';
import { openOwnDialog } from '/js/kernel/own-dialog.js';
import { showFrontendErrorToast, showFrontendSuccessToast } from '/js/kernel/toast.js';
import { choose } from '/js/loadout/loadout-choice.js';
import { createModerator, initModeration } from '/js/loadout/loadout-moderation.js';
import { initReading } from '/js/loadout/loadout-reading.js';
import { initValuesBar } from '/js/loadout/loadout-values-bar.js';

const TAKE_OVER_MODAL = 'loadout-take-over-modal';
const REPORT_MODAL = 'loadout-report-modal';

const container = document.getElementById('shared-loadout');
const takeOverForm = /** @type {HTMLFormElement | null} */ (
    document.getElementById('loadout-take-over-form')
);
const reportForm = /** @type {HTMLFormElement | null} */ (
    document.getElementById('loadout-report-form')
);

/** @typedef {import('/js/kernel/own-dialog.js').OwnDialog} OwnDialog */

/** The present opening of the dialog that takes the loadout over. */
let takingOver = /** @type {OwnDialog | null} */ (null);

/** The present opening of the dialog that reports the loadout. */
let reporting = /** @type {OwnDialog | null} */ (null);

/**
 * Reads a text the page carries for its script.
 *
 * @param {string} name the data attribute's name
 * @returns {string} the text, empty without one
 */
function pageText(name) {
    return container?.dataset[name] || '';
}

/**
 * Finds the choice of what the values are compared with, which every rendering replaces.
 *
 * @returns {HTMLSelectElement | null} the choice, null without values
 */
function basisChoice() {
    const select = document.getElementById('loadout-basis');
    return select instanceof HTMLSelectElement ? select : null;
}

/**
 * Names the page with the chosen basis, so that a peer's change keeps it. Without a choice on the
 * page the server starts with the default loadout.
 *
 * @returns {string} the address
 */
function pageUrl() {
    const choice = basisChoice();
    if (!choice) return location.pathname;
    const query = choice.value ? `basis=${encodeURIComponent(choice.value)}` : 'compared=false';
    return `${location.pathname}?${query}`;
}

const sections = krtPageSections.create({
    topicClass: 'LOADOUT_SHARE',
    sections: { share: { container: '#shared-loadout', fragmentValue: 'share' } },
    pageUrl,
    topic: container?.dataset.liveSyncTopic || null,
    dict: () => ({ refreshError: pageText('loadError') }),
    keys: { refreshErrorKey: 'refreshError' },
    receiver: { coalesceMs: 1500 },
});

/**
 * Names the refusal in the reader's language.
 *
 * @param {any} body the problem body
 * @returns {boolean} true, since the refusal is shown
 */
function showRefusal(body) {
    showFrontendErrorToast(body?.detail || pageText('loadError'));
    return true;
}

initModeration(
    createModerator({
        refresh: () => sections.refresh('share', { broadcast: false }),
        text: pageText,
    }),
    pageText,
);
initValuesBar();
if (container) initReading(container);

container?.addEventListener('change', async ({ target }) => {
    if (!(target instanceof HTMLSelectElement) || target !== basisChoice()) return;
    await choose(target, async () => {
        const [shown] = await sections.refresh('share', { broadcast: false });
        return shown;
    });
    if (document.activeElement === document.body) basisChoice()?.focus();
});

krtEvents.on('click', 'loadout-take-over-open', (button) => {
    const name = takeOverForm?.elements.namedItem('name');
    const ships = document.getElementById('loadout-take-over-ships');
    if (!(name instanceof HTMLInputElement) || !(ships instanceof HTMLTemplateElement)) return;
    document
        .getElementById('loadout-take-over-ship')
        ?.replaceChildren(ships.content.cloneNode(true));
    name.value = button.dataset.name || '';
    takingOver = openOwnDialog(TAKE_OVER_MODAL, { focus: name });
});

krtEvents.on('click', 'loadout-report-open', () => {
    reportForm?.reset();
    reporting = openOwnDialog(REPORT_MODAL);
});

takeOverForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    const dialog = takingOver;
    const form = new FormData(takeOverForm);
    const shipId = String(form.get('shipId') || '');
    const result = await sections.write({
        method: 'POST',
        url: `${location.pathname}/take-over`,
        payload: { shipId, name: String(form.get('name') || '').trim() },
        onConflict: showRefusal,
    });
    if (!result.ok) return;
    if (!dialog?.isShown()) {
        showFrontendSuccessToast(pageText('takenOver'));
        return;
    }
    dialog.close();
    const taken = /** @type {ApiDto<'LoadoutDto'>} */ (result.body);
    location.assign(
        `/hangar/ships/${encodeURIComponent(shipId)}/loadouts?loadout=${encodeURIComponent(taken.id || '')}`,
    );
});

reportForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    const dialog = reporting;
    const text = String(new FormData(reportForm).get('text') || '').trim();
    const result = await sections.write({
        method: 'POST',
        url: `${location.pathname}/reports`,
        payload: { text: text || null },
        successMessage: pageText('reported'),
        onConflict: showRefusal,
    });
    if (result.ok) dialog?.close();
});
