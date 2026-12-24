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

/** The menu on the map with view, layers and star field (REQ-MAP-031). */

import { krtHtml } from '/js/kernel/krt-html.js';
import { updateRegion } from '/js/starmap/starmap-region.js';
import { mapText } from '/js/starmap/starmap-text.js';

/**
 * What the menu shows.
 *
 * @typedef {object} MenuState
 * @property {string[]} views the views on offer
 * @property {string} view the current view
 * @property {{ id: string, name: string, on: boolean }[]} layers the layers and their switches
 * @property {boolean} stars whether the star field shows
 */

/**
 * Hears the choices.
 *
 * @typedef {object} MenuHandlers
 * @property {(view: string) => void} onView hears a chosen view
 * @property {(id: string, on: boolean) => void} onLayer hears a switched layer
 * @property {(on: boolean) => void} onStars hears the switch of the star field
 */

/**
 * Renders the switch of a layer.
 *
 * @param {{ id: string, name: string, on: boolean }} layer the layer
 * @returns {KrtHtml} the switch
 */
function layerSwitch({ id, name, on }) {
    return krtHtml`<label class="krt-switch"><input type="checkbox" role="switch" data-map-layer="${id}"${
        on ? krtHtml` checked` : ''
    }><span>${name}</span></label>`;
}

/**
 * Renders the menu. A choice changes its own control in place, so the focus stays on it.
 *
 * @param {HTMLElement} menu the menu
 * @param {MenuState} state what it shows
 */
export function renderMenu(menu, { views, view, layers, stars }) {
    const find = (/** @type {string} */ selector) =>
        /** @type {HTMLElement} */ (menu.querySelector(selector));
    const name = mapText(`view.${view}`);
    find('[data-map-view-name]').textContent = name;
    find('[aria-controls]').setAttribute('aria-label', mapText('menu', name));
    updateRegion(
        find('[data-map-views]'),
        krtHtml`${views.map(
            (id) =>
                krtHtml`<button type="button" class="krt-segmented__item" data-map-view="${id}" aria-pressed="${String(
                    id === view,
                )}">${mapText(`view.${id}`)}</button>`,
        )}`,
    );
    find('[data-map-layers-title]').hidden = layers.length === 0;
    updateRegion(find('[data-map-layers]'), krtHtml`${layers.map(layerSwitch)}`);
    /** @type {HTMLInputElement} */ (find('[data-map-stars]')).checked = stars;
}

/**
 * Binds the menu: the button opens and closes it, a click outside or Escape closes it, a choice leaves
 * it open.
 *
 * @param {HTMLElement} menu the menu
 * @param {MenuHandlers} handlers hears the choices
 */
export function bindMenu(menu, { onView, onLayer, onStars }) {
    const button = /** @type {HTMLElement} */ (menu.querySelector('[aria-controls]'));
    const panel = /** @type {HTMLElement} */ (menu.querySelector('.map-menu__panel'));
    const show = (/** @type {boolean} */ open) => {
        panel.hidden = !open;
        button.setAttribute('aria-expanded', String(open));
    };
    button.addEventListener('click', () => show(panel.hidden !== false));
    document.addEventListener('pointerdown', (event) => {
        if (!menu.contains(/** @type {Node} */ (event.target))) show(false);
    });
    menu.addEventListener('keydown', (event) => {
        if (event.key !== 'Escape' || panel.hidden) return;
        event.preventDefault();
        show(false);
        button.focus();
    });
    panel.addEventListener('click', (event) => {
        const choice = /** @type {Element} */ (event.target).closest('[data-map-view]');
        if (choice instanceof HTMLElement && choice.dataset.mapView) onView(choice.dataset.mapView);
    });
    panel.addEventListener('change', (event) => {
        const input = /** @type {HTMLInputElement} */ (event.target);
        if (input.dataset.mapLayer) onLayer(input.dataset.mapLayer, input.checked);
        else if (input.hasAttribute('data-map-stars')) onStars(input.checked);
    });
}
