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
 * The loadouts of a member in the member hangar (REQ-LOADOUT-036): an administrator reads them in the
 * window, deletes one, ends a share and bans the member from sharing. The page itself announces a
 * peer's change with `krt:loadouts-changed` and renders its list anew on `krt:loadouts-written`.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { runOnce } from '/js/kernel/run-once.js';
import { showKrtConfirm } from '/js/kernel/toast.js';
import { createModerator, initModeration } from '/js/loadout/loadout-moderation.js';
import { initLoadoutWindow } from '/js/loadout/loadout-window.js';

const root = document.getElementById('member-hangar');

/**
 * Reads a text the page carries for its scripts.
 *
 * @param {string} name the data attribute's name
 * @returns {string} the text, empty without one
 */
function pageText(name) {
    return root?.dataset[name] || '';
}

const view = initLoadoutWindow();

/** Lets the page render its list anew and shows the open window anew. */
async function refresh() {
    document.dispatchEvent(new CustomEvent('krt:loadouts-written'));
    await view?.refresh();
}

initModeration(createModerator({ refresh, text: pageText }), pageText);

document.addEventListener('krt:loadouts-changed', () => view?.refresh());

/**
 * Deletes a loadout and shows the list and the window without it.
 *
 * @param {string} url the loadout
 */
async function deleteLoadout(url) {
    const result = await krtFetch.write({
        method: 'DELETE',
        url,
        successMessage: pageText('loadoutDeleted'),
    });
    if (!result.ok) return;
    view?.close();
    await refresh();
}

krtEvents.on('click', 'member-loadouts-open', (button) => view?.open(button.dataset.url || ''));
krtEvents.on('click', 'member-loadout-delete', async (button) => {
    const title = `${pageText('loadoutDeleteTitle')}: ${button.dataset.name || ''}`;
    const question = pageText('loadoutDeleteQuestion');
    if (!(await showKrtConfirm(title, question, pageText('loadoutDeleteTitle')))) return;
    const url = button.dataset.url || '';
    await runOnce(`delete ${url}`, () => deleteLoadout(url));
});
