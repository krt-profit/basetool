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

/** The dialog about an update whose route changed or is gone meanwhile (REQ-TRADE-067, REQ-TRADE-106). */

import { isCovered, openOwnDialog } from '/js/kernel/own-dialog.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { openedFor } from '/js/traderoute/own-dialog.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Conflict } from '/js/traderoute/route-source.js' */

/** The id of the dialog, which its parts begin with. */
const DIALOG = 'route-conflict-modal';

/**
 * Asks what becomes of an updated route that still shows. While another dialog is open, a message says
 * that the update met something, and the next update asks.
 *
 * @param {Conflict} conflict what the update met
 * @param {() => boolean} holds whether the page still shows the route it asks about
 * @returns {Promise<'reload' | 'save' | null>} open the stored route anew, save as a new one, or
 *     nothing when the dialog was closed, did not open or asked about a route that shows no more
 */
export function askAboutConflict(conflict, holds) {
    if (!holds()) {
        showFrontendErrorToast(routeText('conflict.gone'));
        return Promise.resolve(null);
    }
    if (isCovered()) {
        showFrontendErrorToast(routeText('conflict.later'));
        return Promise.resolve(null);
    }
    const part = (/** @type {string} */ name) =>
        /** @type {HTMLElement} */ (document.getElementById(`${DIALOG}-${name}`));
    const modal = /** @type {HTMLElement} */ (document.getElementById(DIALOG));
    const reload = part('reload');
    part('title').textContent = routeText(`conflict.${conflict}.title`);
    part('text').textContent = routeText(`conflict.${conflict}`);
    reload.hidden = conflict === 'deleted';
    return new Promise((resolve) => {
        modal.addEventListener('close', () => resolve(null), { once: true });
        const opening = openOwnDialog(DIALOG, { focus: part('save') });
        const choose = (/** @type {'reload' | 'save'} */ way) => () => {
            resolve(openedFor(opening, way, holds).current());
            opening.close();
        };
        reload.onclick = choose('reload');
        part('save').onclick = choose('save');
    });
}
