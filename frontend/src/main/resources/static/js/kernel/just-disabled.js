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

/** Tells a control its page disables for the action at hand from one that was disabled before. */

/** Holds the controls disabled since the last microtask; the next one drops them. */
const disabling = new MutationObserver(() => {});
disabling.observe(document, {
    subtree: true,
    attributeFilter: ['disabled'],
    attributeOldValue: true,
});

/**
 * Tells whether a control was enabled until the script that runs now disabled it. The answer holds
 * for the first call only.
 *
 * @param {HTMLButtonElement} control the control
 * @returns {boolean} true when it was disabled just now
 */
export function wasJustDisabled(control) {
    const isNew = disabling
        .takeRecords()
        .some(({ target, oldValue }) => target === control && oldValue === null);
    return isNew && control.disabled;
}
