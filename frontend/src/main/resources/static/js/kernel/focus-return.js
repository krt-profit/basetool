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

/** Returns the focus when what took it over the page is gone. */

/**
 * Focuses a control again, or the one with its id when it was rendered anew meanwhile. When neither
 * takes the focus, `krt:focus-lost` lets the page choose where it goes.
 *
 * @param {Element | null | undefined} control what had the focus; the body had none
 */
export function giveFocusBack(control) {
    if (!(control instanceof HTMLElement) || control === document.body) return;
    const present = control.isConnected ? control : document.getElementById(control.id);
    present?.focus({ preventScroll: true });
    if (present && document.activeElement === present) return;
    document.dispatchEvent(new CustomEvent('krt:focus-lost', { detail: { control } }));
}
