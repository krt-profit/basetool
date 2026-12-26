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

import { krtModal } from '/js/kernel/krt-modal.js';
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { openDialog } from '/js/traderoute/own-dialog.js';
import { routeText } from '/js/traderoute/route-text.js';

/** @import { Conflict } from '/js/traderoute/route-source.js' */

/** The id of the dialog, which its parts begin with. */
const DIALOG = 'route-conflict-modal';

/**
 * Asks what becomes of the working state. While another dialog is open, a message says that the update
 * met something, and the next update asks.
 *
 * @param {Conflict} conflict what the update met
 * @returns {Promise<'reload' | 'save' | null>} open the stored route anew, save as a new one, or
 *     nothing when the dialog was closed or did not open
 */
export function askAboutConflict(conflict) {
    if (krtModal.topmost()) {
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
        reload.onclick = () => {
            resolve('reload');
            krtModal.close(DIALOG);
        };
        part('save').onclick = () => {
            resolve('save');
            krtModal.close(DIALOG);
        };
        modal.addEventListener('close', () => resolve(null), { once: true });
        openDialog(DIALOG, { focus: part('save') });
    });
}
