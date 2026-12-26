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
import { showFrontendErrorToast } from '/js/kernel/toast.js';
import { dropWish } from '/js/traderoute/last-wish.js';
import { fillNotice, sayOnPage } from '/js/traderoute/page-notice.js';
import { routeText } from '/js/traderoute/route-text.js';

/**
 * One opening of a dialog.
 *
 * @typedef {object} Opening
 * @property {() => boolean} isShown whether the dialog still shows this opening
 * @property {() => void} close closes the dialog unless another opening shows
 */

/**
 * One opening of a dialog with a line for its messages.
 *
 * @typedef {Opening & { say: (message: string) => void }} OwnDialog `say` writes a message into the
 *     line of the dialog, or into the one of the page once this opening is gone; an empty one empties
 *     the line
 */

/**
 * What an opening is for.
 *
 * @template T
 * @typedef {object} OpenedFor
 * @property {() => T | null} current tells what the dialog was opened for. Once the page shows another
 *     route, the dialog closes, a message says so and the answer is null, as it is for a dialog that
 *     shows this opening no more
 * @property {() => T | null} settle does the same and closes the dialog in any case
 */

/** How often each dialog was opened, by its id. */
const openings = new Map();

/**
 * Opens a dialog in place of whatever the page waits to open.
 *
 * @param {string} id the dialog
 * @param {{ focus?: Element | null }} [options] the element that gets the focus
 * @returns {Opening} this opening
 */
export function openDialog(id, options) {
    const opening = (openings.get(id) ?? 0) + 1;
    openings.set(id, opening);
    dropWish();
    krtModal.open(id, options);
    const isShown = () => openings.get(id) === opening && krtModal.isOpen(id);
    return {
        isShown,
        close: () => {
            if (isShown()) krtModal.close(id);
        },
    };
}

/**
 * Opens a dialog, which holds an element `data-dialog-notice` for its messages.
 *
 * @param {string} id the dialog
 * @param {{ focus?: Element | null }} [options] the element that gets the focus
 * @returns {OwnDialog} this opening
 */
export function openOwnDialog(id, options) {
    const line = /** @type {HTMLElement} */ (
        document.getElementById(id)?.querySelector('[data-dialog-notice]')
    );
    fillNotice(line, '');
    const opening = openDialog(id, options);
    return {
        ...opening,
        say: (message) => (opening.isShown() ? fillNotice(line, message) : sayOnPage(message)),
    };
}

/**
 * Ties an opening to what it is for, which its confirmation works with instead of what shows by then.
 *
 * @template T
 * @param {Opening} opening the opening
 * @param {T} about all that the confirmation needs of the route
 * @param {() => boolean} holds whether the page still shows that route
 * @returns {OpenedFor<T>} what the opening is for
 */
export function openedFor({ isShown, close }, about, holds) {
    const current = () => {
        if (!isShown()) return null;
        if (holds()) return about;
        close();
        showFrontendErrorToast(routeText('route.changed'));
        return null;
    };
    const settle = () => {
        const held = current();
        close();
        return held;
    };
    return { current, settle };
}
