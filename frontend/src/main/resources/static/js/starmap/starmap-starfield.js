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

/** Scatters the star field behind the map (REQ-MAP-030). It is the same for the same size. */

import { krtHtml } from '/js/kernel/krt-html.js';

/** One star stands on about this many square pixels. */
const AREA_PER_STAR = 5200;

/** The range of radius in pixels and opacity. */
const RADIUS = { least: 0.4, most: 0.85 };
const OPACITY = { least: 0.18, most: 0.48 };

/** Keys that keep the four numbers of a star independent of each other. */
const KEYS = { x: 1, y: 2, radius: 3, opacity: 4 };

/**
 * Turns a star's number into an even fraction with the finaliser of MurmurHash3.
 *
 * @param {number} index the number of the star
 * @param {number} key which of its values
 * @returns {number} a fraction from 0 up to 1
 */
function fraction(index, key) {
    let hash = Math.imul(index * 4 + key, 0x9e3779b1);
    hash = Math.imul(hash ^ (hash >>> 16), 0x85ebca6b);
    hash = Math.imul(hash ^ (hash >>> 13), 0xc2b2ae35);
    return ((hash ^ (hash >>> 16)) >>> 0) / 2 ** 32;
}

/**
 * Scatters the stars.
 *
 * @param {number} width the width of the map area in pixels
 * @param {number} height its height in pixels
 * @returns {{ x: number, y: number, r: number, opacity: number }[]} the stars
 */
export function scatterStars(width, height) {
    const between = (/** @type {{ least: number, most: number }} */ { least, most }, share = 0) =>
        least + (most - least) * share;
    return Array.from({ length: Math.round((width * height) / AREA_PER_STAR) }, (_, index) => ({
        x: fraction(index, KEYS.x) * width,
        y: fraction(index, KEYS.y) * height,
        r: between(RADIUS, fraction(index, KEYS.radius)),
        opacity: between(OPACITY, fraction(index, KEYS.opacity)),
    }));
}

/**
 * Draws the star field.
 *
 * @param {number} width the width of the map area in pixels
 * @param {number} height its height in pixels
 * @returns {KrtHtml} the content of the star field's group
 */
export function starfieldMarkup(width, height) {
    return krtHtml`${scatterStars(width, height).map(
        ({ x, y, r, opacity }) =>
            krtHtml`<circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="${r.toFixed(
                2,
            )}" opacity="${opacity.toFixed(2)}"></circle>`,
    )}`;
}

/**
 * Counts the stars around the viewer that leave about one on every 5,200 square pixels of the map area.
 *
 * @param {{ width: number, height: number }} size the map area in pixels
 * @param {number} angle the angle it is seen under from top to bottom, in radians
 * @returns {number} the number of stars on the whole sphere
 */
export function starsInView({ width, height }, angle) {
    const across = Math.atan((Math.tan(angle / 2) * width) / height);
    const seen = 4 * Math.asin(Math.sin(angle / 2) * Math.sin(across));
    return Math.round(((width * height) / AREA_PER_STAR) * ((4 * Math.PI) / seen));
}

/**
 * Scatters stars evenly around the viewer.
 *
 * @param {number} count how many stars
 * @param {[number, number, number]} colour their red, green and blue from 0 to 1
 * @returns {{ places: Float32Array<ArrayBuffer>, colours: Float32Array<ArrayBuffer> }} three
 *     coordinates per star on the unit sphere, and its colour with its opacity
 */
export function scatterOnSphere(count, colour) {
    const places = new Float32Array(count * 3);
    const colours = new Float32Array(count * 4);
    for (let index = 0; index < count; index++) {
        const angle = fraction(index, KEYS.x) * 2 * Math.PI;
        const z = fraction(index, KEYS.y) * 2 - 1;
        const around = Math.sqrt(1 - z * z);
        const opacity =
            OPACITY.least + (OPACITY.most - OPACITY.least) * fraction(index, KEYS.opacity);
        places.set([around * Math.cos(angle), around * Math.sin(angle), z], index * 3);
        colours.set([...colour, opacity], index * 4);
    }
    return { places, colours };
}
