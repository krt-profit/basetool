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
 * Shows or hides a form hint and ties it to the field it explains through `aria-describedby`
 * while it shows, keeping any other description the field names (the design system's form-hint
 * contract).
 *
 * @param {Element} field the field the hint explains
 * @param {HTMLElement} hint the hint; it carries an id
 * @param {boolean} shown whether the hint shows
 */
export function showFormHint(field, hint, shown) {
    hint.hidden = !shown;
    const ids = (field.getAttribute('aria-describedby') || '')
        .split(/\s+/)
        .filter((id) => id !== '' && id !== hint.id);
    if (shown) {
        ids.push(hint.id);
    }
    if (ids.length > 0) {
        field.setAttribute('aria-describedby', ids.join(' '));
    } else {
        field.removeAttribute('aria-describedby');
    }
}
