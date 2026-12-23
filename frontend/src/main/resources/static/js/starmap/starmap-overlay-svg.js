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

/** Draws the placed data of the layers with the patterns of the design system (REQ-MAP-031). */

import { krtHtml } from '/js/kernel/krt-html.js';

/** @import { LayerState } from '/js/starmap/starmap-layers.js' */
/** @import { MapOverlay } from '/js/starmap/starmap-overlay.js' */

/** @type {Record<LayerState, string>} */
const STATE_CLASS = {
    planned: '',
    current: ' is-current',
    done: ' is-done',
    unknown: ' is-unknown',
};

/** The size of each sign in pixels. */
const SIGN_SIZE = { ship: [26, 20], warning: [20, 20], stock: [15, 15] };

/** The height of a badge, and the room beside its text, in pixels. */
const BADGE = { height: 17, character: 6.6, padding: 12 };

/** How far the text of a way stands above it, in pixels. */
const LABEL_RISE = 8;

/** The shortest way that carries an arrow, in pixels. */
const ARROW_FROM = 40;

/**
 * Writes a number with one decimal.
 *
 * @param {number} value the number
 * @returns {string} the text
 */
function decimal(value) {
    return String(Math.round(value * 10) / 10);
}

/**
 * Draws the ways: their halo below all of them, then line, arrow and text.
 *
 * @param {MapOverlay['paths']} paths the ways
 * @returns {KrtHtml} the drawing
 */
export function pathsMarkup(paths) {
    const course = (/** @type {MapOverlay['paths'][number]} */ { from, to }) =>
        `M${decimal(from[0])} ${decimal(from[1])}L${decimal(to[0])} ${decimal(to[1])}`;
    const group = (/** @type {MapOverlay['paths'][number]} */ path, /** @type {KrtHtml} */ inner) =>
        krtHtml`<g class="map-path${path.look === 'measure' ? ' map-path--measure' : ''}">${inner}</g>`;
    return krtHtml`${paths.map((path) =>
        group(path, krtHtml`<path class="map-path__halo" d="${course(path)}"></path>`),
    )}${paths.map((path) => {
        const [x, y] = [(path.from[0] + path.to[0]) / 2, (path.from[1] + path.to[1]) / 2];
        const [dx, dy] = [path.to[0] - path.from[0], path.to[1] - path.from[1]];
        const angle = (Math.atan2(dy, dx) * 180) / Math.PI;
        const state = STATE_CLASS[path.state];
        const arrow =
            path.look === 'route' && path.state !== 'unknown' && Math.hypot(dx, dy) >= ARROW_FROM
                ? krtHtml`<path class="map-path__arrow${state}" d="M-5 -5L5 0L-5 5" transform="translate(${decimal(
                      x,
                  )} ${decimal(y)}) rotate(${decimal(angle)})"></path>`
                : '';
        const label = path.label
            ? krtHtml`<text class="map-path__label" x="${decimal(x)}" y="${decimal(
                  y - LABEL_RISE,
              )}">${path.label}</text>`
            : '';
        return group(
            path,
            krtHtml`<path class="map-path__line${state}" d="${course(path)}"></path>${arrow}${label}`,
        );
    })}`;
}

/**
 * Draws the badges and signs, which lie over the markers.
 *
 * @param {Pick<MapOverlay, 'badges' | 'signs'>} overlay the placed data
 * @returns {KrtHtml} the drawing
 */
export function marksMarkup({ badges, signs }) {
    return krtHtml`${signs.map(({ at, sign, angle }) => {
        const stock = sign.startsWith('stock-');
        const [width, height] =
            SIGN_SIZE[/** @type {keyof typeof SIGN_SIZE} */ (stock ? 'stock' : sign)];
        const turned = sign === 'ship' ? krtHtml` rotate(${decimal(angle)})` : '';
        const [left, top] = stock ? [0, -height + 4] : [-width / 2, -height / 2];
        return krtHtml`<use class="map-${stock ? 'stock' : sign}" href="#krt-map-${sign}" transform="translate(${decimal(
            at[0],
        )} ${decimal(at[1])})${turned}" x="${decimal(left)}" y="${decimal(
            top,
        )}" width="${width}" height="${height}"></use>`;
    })}${badges.map(({ at, text, state, look }) => {
        const width = Math.max(20, text.length * BADGE.character + BADGE.padding);
        return krtHtml`<g class="map-badge${look === 'measure' ? ' map-badge--measure' : ''}${
            STATE_CLASS[state]
        }" transform="translate(${decimal(at[0])} ${decimal(
            at[1],
        )})"><rect class="map-badge__box" x="${decimal(-width / 2)}" y="${-BADGE.height / 2}" width="${decimal(
            width,
        )}" height="${BADGE.height}" rx="4"></rect><text class="map-badge__text">${text}</text></g>`;
    })}`;
}
