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
 * The lines that lead to other members' loadouts (REQ-LOADOUT-035): one request fetches those of a
 * part of the page's rows, and each opens the window. The page asks for them with
 * `krt:loadout-lines` and announces a peer's change with `krt:loadouts-changed`.
 */

import { krtEvents } from '/js/kernel/event-delegation.js';
import { krtFetch } from '/js/kernel/krt-fetch.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { placeLoadoutLines } from '/js/loadout/loadout-places.js';
import { initLoadoutWindow } from '/js/loadout/loadout-window.js';

/**
 * Fills a part of the rows, which names its address in `data-loadouts-url`.
 *
 * @param {HTMLElement} group the rows
 * @returns {Promise<void>} settles once the lines stand or the failure is shown
 */
async function show(group) {
    const url = group.dataset.loadoutsUrl;
    if (!url) return;
    const response = await krtFetch.get(url).catch(() => null);
    if (response?.ok) placeLoadoutLines(group, await response.text());
    else showFrontendErrorToast(group.dataset.loadoutsError || '');
}

const view = initLoadoutWindow();
krtEvents.on('click', 'loadout-window-open', (button) => view?.open(button.dataset.url || ''));
document.addEventListener('krt:loadout-lines', (event) => show(event.detail.group));
document.addEventListener('krt:loadouts-changed', () => view?.refresh());
