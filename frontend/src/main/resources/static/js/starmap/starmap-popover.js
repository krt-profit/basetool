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

/** Opens and closes a menu on the map: its button does both, a click outside or Escape closes it. */

/**
 * Binds a menu.
 *
 * @param {HTMLElement} menu the menu with its button and its `.map-menu__panel`
 * @returns {{ panel: HTMLElement, close: () => void }} the panel, and what closes it and hands the
 *     focus to the button
 */
export function bindPopover(menu) {
    const button = /** @type {HTMLElement} */ (menu.querySelector('[aria-controls]'));
    const panel = /** @type {HTMLElement} */ (menu.querySelector('.map-menu__panel'));
    const show = (/** @type {boolean} */ open) => {
        panel.hidden = !open;
        button.setAttribute('aria-expanded', String(open));
    };
    const close = () => {
        show(false);
        button.focus();
    };
    button.addEventListener('click', () => show(panel.hidden !== false));
    document.addEventListener('pointerdown', (event) => {
        if (!menu.contains(/** @type {Node} */ (event.target))) show(false);
    });
    menu.addEventListener('keydown', (event) => {
        if (event.key !== 'Escape' || event.defaultPrevented || panel.hidden) return;
        event.preventDefault();
        close();
    });
    return { panel, close };
}
