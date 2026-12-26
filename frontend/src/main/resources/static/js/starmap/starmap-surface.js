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
 * Computes the surfaces of the celestial bodies (REQ-MAP-029): three layers of noise over the unit
 * sphere, turned into the four steps of a surface type and seeded by the body's id. The axis z points
 * to the north pole, which a disc shows in its middle. It knows nothing of the page.
 */

/** Brightness of a planet or moon, so its symbols and names stay readable. */
const DIMMED = 0.62;

/** Brightness a body keeps at its limb when seen from above. */
export const LIMB = 0.55;

/** Weight and frequency of the layers of noise. */
const NOISE_LAYERS = [
    [0.55, 1],
    [0.3, 2.1],
    [0.15, 4.3],
];

/** How far the unit sphere is spread over the lattice and moved off its origin. */
const SPREAD = { by: 2.4, from: 9 };

/** The bounds of evenly graded steps, used by every type without a pattern of its own. */
const EVEN = [0.39, 0.5, 0.61];

/** Red, green, blue and opacity. */
const CHANNELS = 4;

/** @typedef {(relief: number, x: number, y: number, z: number, seed: number) => number} StepPattern */

/** @typedef {[number, number, number]} Colour */

/**
 * Hashes a lattice point.
 *
 * @param {number} x the first coordinate
 * @param {number} y the second coordinate
 * @param {number} z the third coordinate
 * @param {number} seed the seed
 * @returns {number} a number from 0 to 1
 */
function latticeValue(x, y, z, seed) {
    let n =
        Math.imul(x, 374761393) ^
        Math.imul(y, 668265263) ^
        Math.imul(z, 2147483647) ^
        Math.imul(seed, 1274126177);
    n = Math.imul(n ^ (n >>> 13), 1274126177);
    return ((n ^ (n >>> 16)) >>> 0) / 0xffffffff;
}

/**
 * Eases a fraction so that noise has no visible lattice.
 *
 * @param {number} fraction the fraction
 * @returns {number} the eased fraction
 */
function eased(fraction) {
    return fraction * fraction * (3 - 2 * fraction);
}

/**
 * Finds the smooth noise at a point.
 *
 * @param {number} x the first coordinate
 * @param {number} y the second coordinate
 * @param {number} z the third coordinate
 * @param {number} seed the seed
 * @returns {number} a number from 0 to 1
 */
function noiseAt(x, y, z, seed) {
    const [cx, cy, cz] = [Math.floor(x), Math.floor(y), Math.floor(z)];
    const [ex, ey, ez] = [eased(x - cx), eased(y - cy), eased(z - cz)];
    let sum = 0;
    for (let k = 0; k < 2; k++) {
        const wz = k ? ez : 1 - ez;
        for (let j = 0; j < 2; j++) {
            const wy = wz * (j ? ey : 1 - ey);
            sum +=
                wy *
                ((1 - ex) * latticeValue(cx, cy + j, cz + k, seed) +
                    ex * latticeValue(cx + 1, cy + j, cz + k, seed));
        }
    }
    return sum;
}

/**
 * Finds the relief at a point of the unit sphere.
 *
 * @param {number} x the first coordinate
 * @param {number} y the second coordinate
 * @param {number} z the third coordinate
 * @param {number} seed the seed
 * @returns {number} a number from 0 to 1
 */
function reliefAt(x, y, z, seed) {
    const [u, v, w] = [
        x * SPREAD.by + SPREAD.from,
        y * SPREAD.by + SPREAD.from,
        z * SPREAD.by + SPREAD.from,
    ];
    return NOISE_LAYERS.reduce(
        (sum, [weight, frequency], layer) =>
            sum + weight * noiseAt(u * frequency, v * frequency, w * frequency, seed + layer),
        0,
    );
}

/**
 * Finds the step a value falls into.
 *
 * @param {number} value the value
 * @param {number[]} bounds the upper bounds of the first three steps
 * @returns {number} the step from 0 to 3
 */
function stepOf(value, [first, second, third]) {
    if (value < first) return 0;
    if (value < second) return 1;
    return value < third ? 2 : 3;
}

/**
 * The patterns of the surface types.
 *
 * @type {Readonly<Record<string, StepPattern>>}
 */
const PATTERNS = {
    gas: (n, x, y, z) => stepOf(Math.sin(z * 11 + n * 3) / 2 + 0.5, [0.25, 0.5, 0.75]),
    city: (n, x, y, z, seed) =>
        n > 0.42 && noiseAt(x * 26 + 40, y * 26 + 40, z * 26 + 40, seed) > 0.8
            ? 3
            : stepOf(n, [0.435, 0.652, Infinity]),
    temperate: (n, x, y, z) => (Math.abs(z) > 0.93 ? 3 : stepOf(n, [0.44, 0.51, 0.62])),
    volcanic: (n) => (Math.abs(n - 0.5) < 0.018 ? 3 : stepOf(n, [0.42, 0.55, Infinity])),
    desert: (n, x, y, z) => stepOf(n + 0.06 * Math.sin(z * 24 + n * 9), EVEN),
};

/**
 * Turns the id of a body into the seed of its surface with the hash FNV-1a.
 *
 * @param {string} id the body
 * @returns {number} the seed, a whole number below 2^31
 */
export function seedOf(id) {
    let hash = 0x811c9dc5;
    for (let i = 0; i < id.length; i++) {
        hash = Math.imul(hash ^ id.charCodeAt(i), 0x01000193);
    }
    return hash >>> 1;
}

/**
 * Names the painted surface of a body, which changes with its type.
 *
 * @param {{ id: string, surface: string | null }} body the body
 * @returns {string} the id of its pattern in the page
 */
export function surfaceKey({ id, surface }) {
    return `starmap-surface-${surface}-${id}`;
}

/**
 * Finds the step of a surface at any point of the unit sphere.
 *
 * @param {string} surface the surface type
 * @param {number} seed the seed of the body
 * @returns {(x: number, y: number, z: number) => number} tells the step from 0 to 3 at a point
 */
export function surfaceSteps(surface, seed) {
    const pattern = PATTERNS[surface] ?? ((/** @type {number} */ n) => stepOf(n, EVEN));
    return (x, y, z) => pattern(reliefAt(x, y, z, seed), x, y, z, seed);
}

/**
 * Tells how bright the colours of a surface are drawn.
 *
 * @param {string} surface the surface type
 * @returns {number} a share from 0 to 1
 */
function brightnessOf(surface) {
    return surface === 'star' ? 1 : DIMMED;
}

/**
 * Paints the disc of a body as seen from above; outside the disc it stays transparent.
 *
 * @param {{ id: string, surface: string }} body the body
 * @param {Colour[]} palette the four colours of its surface type
 * @param {number} size the width and height in pixels
 * @returns {Uint8ClampedArray<ArrayBuffer>} the pixels, four channels each
 */
export function paintDisc({ id, surface }, palette, size) {
    const pixels = new Uint8ClampedArray(size * size * CHANNELS);
    const stepAt = surfaceSteps(surface, seedOf(id));
    const brightness = brightnessOf(surface);
    const shaded = surface === 'star' ? 0 : 1 - LIMB;
    for (let row = 0; row < size; row++) {
        const y = 1 - ((row + 0.5) / size) * 2;
        for (let column = 0; column < size; column++) {
            const x = ((column + 0.5) / size) * 2 - 1;
            const height = 1 - x * x - y * y;
            if (height < 0) continue;
            const z = Math.sqrt(height);
            const light = brightness * (1 - shaded * (1 - z));
            const at = (row * size + column) * CHANNELS;
            const [red, green, blue] = palette[stepAt(x, y, z)];
            pixels[at] = red * light;
            pixels[at + 1] = green * light;
            pixels[at + 2] = blue * light;
            pixels[at + 3] = 255;
        }
    }
    return pixels;
}

/**
 * Paints a body all around, in the layout of a sphere's texture: columns run eastwards from the
 * negative x axis, rows from the south pole to the north pole. The light is left to the scene.
 *
 * @param {{ id: string, surface: string }} body the body
 * @param {Colour[]} palette the four colours of its surface type
 * @param {{ width: number, height: number }} size the width and height in pixels
 * @returns {Uint8ClampedArray<ArrayBuffer>} the pixels, four channels each
 */
export function paintGlobe({ id, surface }, palette, { width, height }) {
    const pixels = new Uint8ClampedArray(width * height * CHANNELS);
    const stepAt = surfaceSteps(surface, seedOf(id));
    const brightness = brightnessOf(surface);
    for (let row = 0; row < height; row++) {
        const polar = (1 - (row + 0.5) / height) * Math.PI;
        const [around, z] = [Math.sin(polar), Math.cos(polar)];
        for (let column = 0; column < width; column++) {
            const angle = ((column + 0.5) / width) * 2 * Math.PI;
            const step = stepAt(-Math.cos(angle) * around, -Math.sin(angle) * around, z);
            const at = (row * width + column) * CHANNELS;
            const [red, green, blue] = palette[step];
            pixels[at] = red * brightness;
            pixels[at + 1] = green * brightness;
            pixels[at + 2] = blue * brightness;
            pixels[at + 3] = 255;
        }
    }
    return pixels;
}
