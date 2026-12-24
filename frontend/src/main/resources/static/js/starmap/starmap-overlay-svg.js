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
import { lengthOf } from '/js/starmap/starmap-courses.js';

/** @import { ScreenPoint } from '/js/starmap/starmap-frame.js' */
/** @import { LayerPath, LayerState } from '/js/starmap/starmap-layers.js' */
/** @import { MapOverlay } from '/js/starmap/starmap-overlay.js' */
/** @import { WayExit } from '/js/starmap/starmap-ways.js' */

/** @type {Record<LayerState | 'through', string>} */
const STATE_CLASS = {
    planned: '',
    current: ' is-current',
    done: ' is-done',
    unknown: ' is-unknown',
    through: ' is-through',
};

/** The size of each sign in pixels. */
const SIGN_SIZE = { ship: [26, 20], warning: [20, 20], stock: [15, 15] };

/** The height of a badge, and the room beside its text, in pixels. */
const BADGE = { height: 17, character: 6.6, padding: 12 };

/** How far the text line of a way lies below its middle, in pixels. */
const WAY_BASELINE = 4;

/** The radius of a waypoint, in pixels. */
const POINT_RADIUS = 3;

/** The height of an exit mark and of what a tap on it takes, in pixels. */
const EXIT_HEIGHT = { box: 22, hit: 44 };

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
 * Writes the course of a line.
 *
 * @param {ScreenPoint[]} points its points
 * @returns {string} the value of `d`
 */
function courseText(points) {
    return points
        .map(([x, y], index) => `${index === 0 ? 'M' : 'L'}${decimal(x)} ${decimal(y)}`)
        .join('');
}

/**
 * Groups parts of a way in its look.
 *
 * @param {LayerPath['look']} look the look
 * @param {KrtHtml | KrtHtml[]} inner the parts
 * @returns {KrtHtml} the group
 */
function wayGroup(look, inner) {
    return krtHtml`<g class="map-path${look === 'measure' ? ' map-path--measure' : ''}">${inner}</g>`;
}

/**
 * Draws the ways: their halo below all of them, then lines, arrow and text, and the waypoints on top.
 *
 * @param {Pick<MapOverlay, 'paths' | 'points'>} overlay the placed ways
 * @returns {KrtHtml} the drawing
 */
export function pathsMarkup({ paths, points }) {
    return krtHtml`${paths.map(({ look, runs }) =>
        wayGroup(
            look,
            runs.map(
                (run) =>
                    krtHtml`<path class="map-path__halo" d="${courseText(run.points)}"></path>`,
            ),
        ),
    )}${paths.map(({ look, runs, state, label, middle }) => {
        const stateClass = STATE_CLASS[state];
        const length = Math.max(...runs.map((run) => lengthOf(run.points)));
        const lines = runs.map(
            (run) =>
                krtHtml`<path class="map-path__line${run.through ? STATE_CLASS.through : stateClass}" d="${courseText(
                    run.points,
                )}"></path>`,
        );
        const arrow =
            look === 'route' && state !== 'unknown' && length >= ARROW_FROM
                ? krtHtml`<path class="map-path__arrow${stateClass}" d="M-5 -5L5 0L-5 5" transform="translate(${decimal(
                      middle.at[0],
                  )} ${decimal(middle.at[1])}) rotate(${decimal(middle.angle)})"></path>`
                : '';
        const text = label
            ? krtHtml`<text class="map-path__label" x="${decimal(label.at[0])}" y="${decimal(
                  label.at[1] + WAY_BASELINE,
              )}">${label.text}</text>`
            : '';
        return wayGroup(look, krtHtml`${lines}${arrow}${text}`);
    })}${points.map(({ at, look }) =>
        wayGroup(
            look,
            krtHtml`<circle class="map-path__point" cx="${decimal(at[0])}" cy="${decimal(at[1])}" r="${POINT_RADIUS}"></circle>`,
        ),
    )}`;
}

/**
 * Draws a mark where ways leave or enter the level, as a button that leads to the other level.
 *
 * @param {WayExit} exit the mark
 * @returns {KrtHtml} the drawing
 */
function exitMarkup({ at, width, to, text }) {
    const left = decimal(-width / 2);
    const tall = (/** @type {number} */ height) =>
        krtHtml`x="${left}" y="${-height / 2}" width="${decimal(width)}" height="${height}"`;
    return krtHtml`<g class="map-exit" role="button" tabindex="0" data-map-exit="${to}" aria-label="${text.replace(/^‹ | ›$/g, '')}" transform="translate(${decimal(
        at[0],
    )} ${decimal(at[1])})"><rect class="map-exit__hit" ${tall(EXIT_HEIGHT.hit)}></rect><rect class="map-exit__box" ${tall(
        EXIT_HEIGHT.box,
    )} rx="4"></rect><text class="map-exit__text">${text}</text></g>`;
}
/**
 * Draws the badges, signs and exit marks, which lie over the markers.
 *
 * @param {Pick<MapOverlay, 'badges' | 'signs' | 'exits'>} overlay the placed data
 * @returns {KrtHtml} the drawing
 */
export function marksMarkup({ badges, signs, exits }) {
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
    })}${exits.map(exitMarkup)}`;
}
