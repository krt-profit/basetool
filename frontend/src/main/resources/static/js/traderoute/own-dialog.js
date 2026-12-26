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

/**
 * One opening of a dialog.
 *
 * @typedef {object} OwnDialog
 * @property {() => boolean} isShown whether the dialog still shows this opening
 * @property {() => void} close closes the dialog unless it shows another opening
 */

/**
 * How often each dialog was opened.
 *
 * @type {Map<string, number>}
 */
const openings = new Map();

/**
 * Opens a dialog.
 *
 * @param {string} id the dialog's id
 * @param {{ focus: Element }} options the element that gets the focus
 * @returns {OwnDialog} this opening
 */
export function openOwnDialog(id, options) {
    const opening = (openings.get(id) ?? 0) + 1;
    openings.set(id, opening);
    krtModal.open(id, options);
    const isShown = () => openings.get(id) === opening && krtModal.isOpen(id);
    return {
        isShown,
        close: () => {
            if (isShown()) krtModal.close(id);
        },
    };
}
