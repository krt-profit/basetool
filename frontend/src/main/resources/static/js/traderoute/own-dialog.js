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

/** Tells the openings of a dialog apart, for an answer that comes when another use has it open. */

import { krtModal } from '/js/kernel/krt-modal.js';
import { dropWish } from '/js/traderoute/last-wish.js';
import { fillNotice, sayOnPage } from '/js/traderoute/page-notice.js';

/**
 * One opening of a dialog.
 *
 * @typedef {object} OwnDialog
 * @property {() => boolean} isShown whether the dialog still shows this opening
 * @property {() => void} close closes the dialog unless another opening shows
 * @property {(message: string) => void} say writes a message into the line of the dialog, or into the
 *     one of the page once this opening is gone; an empty one empties the line
 */

/**
 * Opens a dialog in place of whatever the page waits to open.
 *
 * @param {string} id the dialog
 * @param {{ focus?: Element | null }} [options] the element that gets the focus
 */
export function openDialog(id, options) {
    dropWish();
    krtModal.open(id, options);
}

/** How often each dialog was opened, by its id. */
const openings = new Map();

/**
 * Opens a dialog, which holds an element `data-dialog-notice` for its messages.
 *
 * @param {string} id the dialog
 * @param {{ focus?: Element | null }} [options] the element that gets the focus
 * @returns {OwnDialog} this opening
 */
export function openOwnDialog(id, options) {
    const opening = (openings.get(id) ?? 0) + 1;
    openings.set(id, opening);
    const line = /** @type {HTMLElement} */ (
        document.getElementById(id)?.querySelector('[data-dialog-notice]')
    );
    fillNotice(line, '');
    openDialog(id, options);
    const isShown = () => openings.get(id) === opening && krtModal.isOpen(id);
    return {
        isShown,
        close: () => {
            if (isShown()) krtModal.close(id);
        },
        say: (message) => (isShown() ? fillNotice(line, message) : sayOnPage(message)),
    };
}
